package com.example.domain.pdf

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

/** Local-only word recognition; independent of network AI and the drawing hot path. */
internal class ContextualHandwriting {
    private val templates = LinkedHashMap<String, List<List<Pair<Float, Float>>>>()
    private var precedingText = ""
    private var precedingPage = -1

    private fun model(tag: String): DigitalInkRecognitionModel? =
        DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)?.let { DigitalInkRecognitionModel.builder(it).build() }

    suspend fun prepare(tag: String) = withContext(Dispatchers.IO) {
        try {
            val model = model(tag) ?: return@withContext
            val manager = RemoteModelManager.getInstance()
            if (!manager.isModelDownloaded(model).await()) {
                manager.download(model, DownloadConditions.Builder().requireWifi().build()).await()
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* normal geometric smoothing remains usable */ }
    }

    suspend fun refine(strokes: List<PdfPageAnnotation>, tag: String, aspect: Float): List<PdfPageAnnotation>? =
        withContext(Dispatchers.Default) {
            if (strokes.isEmpty() || strokes.size > 24 || strokes.any { !eligible(it) }) return@withContext null
            val text = try {
                val model = model(tag) ?: return@withContext null
                if (!RemoteModelManager.getInstance().isModelDownloaded(model).await()) return@withContext null
                val ink = Ink.builder()
                for (annotation in strokes) {
                    val builder = Ink.Stroke.builder()
                    // The API supports coordinates without timestamps; preserve real stroke ordering.
                    annotation.points.forEach { p -> builder.addPoint(Ink.Point.create(p.x * aspect * 1000f, p.y * 1000f)) }
                    ink.addStroke(builder.build())
                }
                val recognizer = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
                try {
                    val context = RecognitionContext.builder()
                        .setPreContext(if (precedingPage == strokes.first().pageNumber) precedingText.takeLast(20) else "")
                        .build()
                    recognizer.recognize(ink.build(), context).await().candidates.firstOrNull()?.text?.trim().orEmpty()
                } finally { recognizer.close() }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { return@withContext null }
            // Text recognizers do not expose reliable confidence. Require a repeated token and
            // a close geometric match, rather than replacing ink from a transcription alone.
            if (text.length !in 2..32 || text.any { !it.isLetter() && !it.isWhitespace() && it.category !in setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK) }) return@withContext null
            if (tag == "ar" && text.none { it in '\u0600'..'\u06ff' }) return@withContext null
            if (tag != "ar" && text.none { it in 'A'..'Z' || it in 'a'..'z' }) return@withContext null
            if (precedingPage != strokes.first().pageNumber) precedingText = ""
            precedingPage = strokes.first().pageNumber
            precedingText = (precedingText + " " + text).takeLast(20)
            val paths = strokes.map { it.points }
            val frames = paths.map { frame(it) ?: emptyList() }
            val key = "$tag:$text:${strokes.size}"
            val previous = templates[key]
            templates[key] = frames
            if (templates.size > 32) templates.remove(templates.keys.first())
            if (previous == null) return@withContext null
            val now = System.currentTimeMillis()
            val changed = strokes.mapIndexed { index, stroke ->
                val improved = refineStroke(stroke.points, previous[index])
                if (improved == stroke.points) stroke else stroke.copy(points = improved, updatedAtMillis = now)
            }
            changed.takeIf { it != strokes }
        }

    companion object {
        fun eligible(stroke: PdfPageAnnotation): Boolean =
            stroke.tool in PdfAnnotationTool.PEN_FAMILY && !stroke.isReaderMetadata &&
                !stroke.isStickyNote && stroke.textOverlay.isBlank() && stroke.points.isNotEmpty() &&
                stroke.points.size <= 2048 && stroke.boundingBox.height <= .13f && stroke.boundingBox.width <= .30f

        fun near(previous: PdfPageAnnotation, next: PdfPageAnnotation): Boolean {
            if (previous.pdfFileId != next.pdfFileId || previous.pageNumber != next.pageNumber ||
                previous.customLayerId != next.customLayerId || previous.tool != next.tool ||
                previous.colorArgb != next.colorArgb) return false
            val a = previous.boundingBox; val b = next.boundingBox
            return abs(a.y + a.height/2 - b.y - b.height/2) < .075f &&
                maxOf(0f, b.x - a.x - a.width, a.x - b.x - b.width) < .065f
        }

        /** Chord-local samples preserve the original stroke's endpoints, angle and overall scale. */
        internal fun frame(points: List<NormalizedStrokePoint>): List<Pair<Float, Float>>? {
            if (points.size < 4 || HandwritingBeautifier.isTinyDotOrDiacritic(points)) return null
            val a = points.first(); val b = points.last()
            val dx = b.x - a.x; val dy = b.y - a.y
            val length = hypot(dx, dy)
            if (length < .012f) return null // closed loops and dots are left untouched
            return (0..32).map { i ->
                val t = i * points.lastIndex / 32f
                val lo = t.toInt(); val hi = (lo+1).coerceAtMost(points.lastIndex); val f = t-lo
                val x = points[lo].x*(1-f)+points[hi].x*f-a.x
                val y = points[lo].y*(1-f)+points[hi].y*f-a.y
                (x*dx+y*dy)/(length*length) to (-x*dy+y*dx)/(length*length)
            }
        }

        internal fun refineStroke(points: List<NormalizedStrokePoint>, template: List<Pair<Float, Float>>): List<NormalizedStrokePoint> {
            val current = frame(points) ?: return points
            if (template.size != current.size) return points
            val meanError = current.indices.map { i ->
                hypot(current[i].first-template[i].first, current[i].second-template[i].second)
            }.average()
            if (meanError > .075 || meanError < .002) return points
            val a = points.first(); val b = points.last(); val dx = b.x-a.x; val dy = b.y-a.y
            return points.mapIndexed { i,p ->
                if (i == 0 || i == points.lastIndex) p else {
                    val t = i * 32f / points.lastIndex
                    val lo = t.toInt(); val hi = (lo+1).coerceAtMost(32); val f = t-lo
                    val u = template[lo].first*(1-f)+template[hi].first*f
                    val v = template[lo].second*(1-f)+template[hi].second*f
                    val mx = (a.x + u*dx-v*dy-p.x)*.24f
                    val my = (a.y + u*dy+v*dx-p.y)*.24f
                    val length = hypot(mx,my)
                    val scale = if (length > .0012f) .0012f/length else 1f
                    p.copy(x = p.x+mx*scale, y = p.y+my*scale).clamped()
                }
            }
        }
    }
}
