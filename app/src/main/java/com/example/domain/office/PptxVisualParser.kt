package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Pure-Kotlin offline PowerPoint (.pptx) visual parser.
 * Extracts exact slide dimensions, theme palette, slideMaster -> slideLayout -> slide background &
 * style inheritance, gradient fills, flipped connectors, image crops, corner radii, tables,
 * charts, high-resolution embedded images (up to 2400px ARGB_8888), and speaker notes.
 */
object PptxVisualParser {

    private const val MAX_IMAGE_DIM_PX = 2400
    private const val MAX_MEDIA_BYTES = 24 * 1024 * 1024
    private const val MAX_CUMULATIVE_MEDIA_BYTES = 28L * 1024L * 1024L
    private const val MAX_SLIDES = 250
    private val parseMediaBudgetUsed = ThreadLocal.withInitial { LongArray(1) }
    private val parseDownscaledMedia = ThreadLocal.withInitial { BooleanArray(1) }

    suspend fun parse(file: File, useCache: Boolean = true): PptxPresentation = withContext(Dispatchers.IO) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (!file.exists() || file.length() < 20L) {
            OfficeDocumentCache.invalidateFile(file)
            return@withContext PptxPresentation(warningMessage = "Presentation file is missing or empty.")
        }
        if (useCache) {
            OfficeDocumentCache.getPptx(file)?.let { return@withContext it }
        }
        val startNs = System.nanoTime()
        parseMediaBudgetUsed.get()?.set(0, 0L)
        parseDownscaledMedia.get()?.set(0, false)
        try {
            val result = ZipFile(file).use { zip ->
                val (slideW, slideH) = parseSlideSize(zip)
                val theme = parseThemePalette(zip)
                val allSlidePaths = resolveOrderedSlidePaths(zip)
                val truncatedSlides = allSlidePaths.size > MAX_SLIDES
                val orderedSlidePaths = allSlidePaths.take(MAX_SLIDES)
                val bitmapCache = HashMap<String, Bitmap>()
                val unsupported = linkedSetOf<String>()

                val slides = orderedSlidePaths.mapIndexed { idx, slidePath ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val relsPath = slidePath.replace(
                        Regex("^ppt/slides/([^/]+)$"),
                        "ppt/slides/_rels/$1.rels"
                    )
                    val rels = parseRelationships(zip, relsPath)
                    val slideXml = readEntryText(zip, slidePath) ?: ""
                    collectUnsupportedSlideFeatures(slideXml, unsupported)
                    val notesPath = rels.values.firstOrNull { it.contains("notesSlides/") }
                        ?.let { normalizeZipPath("ppt/slides", it) }
                    val notesText = notesPath?.let { parseNotesText(readEntryText(zip, it)) }.orEmpty()

                    // Inherit background, decorative shapes, placeholder bounds, and txStyles from slideMaster -> slideLayout
                    val layoutPath = rels.values.firstOrNull { it.contains("slideLayouts/") }
                        ?.let { normalizeZipPath("ppt/slides", it) }
                    var masterData: MasterOrLayoutData? = null
                    val layoutData: MasterOrLayoutData? = layoutPath?.let { lp ->
                        val lpXml = readEntryText(zip, lp) ?: ""
                        val lpRelsPath = lp.replace(Regex("^ppt/slideLayouts/([^/]+)$"), "ppt/slideLayouts/_rels/$1.rels")
                        val lpRels = parseRelationships(zip, lpRelsPath)
                        val masterPath = lpRels.values.firstOrNull { it.contains("slideMasters/") }
                            ?.let { normalizeZipPath("ppt/slideLayouts", it) }
                        masterData = masterPath?.let { mp ->
                            val mpXml = readEntryText(zip, mp) ?: ""
                            val mpRelsPath = mp.replace(Regex("^ppt/slideMasters/([^/]+)$"), "ppt/slideMasters/_rels/$1.rels")
                            val mpRels = parseRelationships(zip, mpRelsPath)
                            parseMasterOrLayoutData(
                                xml = mpXml,
                                slideW = slideW.toFloat().coerceAtLeast(1f),
                                slideH = slideH.toFloat().coerceAtLeast(1f),
                                theme = theme,
                                rels = mpRels,
                                zip = zip,
                                baseDir = "ppt/slideMasters",
                                bitmapCache = bitmapCache
                            )
                        }
                        parseMasterOrLayoutData(
                            xml = lpXml,
                            slideW = slideW.toFloat().coerceAtLeast(1f),
                            slideH = slideH.toFloat().coerceAtLeast(1f),
                            theme = theme,
                            rels = lpRels,
                            zip = zip,
                            baseDir = "ppt/slideLayouts",
                            bitmapCache = bitmapCache
                        )
                    }

                    val slideBg = extractBackground(slideXml, theme, zip, "ppt/slides", rels, bitmapCache)
                        ?: layoutData?.background
                        ?: masterData?.background
                        ?: PptxBackground(solidColor = theme.resolve("bg1") ?: AndroidColor.WHITE)

                    val showMasterSp = parseShowMasterShapes(slideXml)
                    val slideElements = parseSlideElements(
                        xml = slideXml,
                        slideW = slideW.toFloat().coerceAtLeast(1f),
                        slideH = slideH.toFloat().coerceAtLeast(1f),
                        theme = theme,
                        rels = rels,
                        zip = zip,
                        bitmapCache = bitmapCache,
                        layoutData = layoutData,
                        masterData = masterData
                    )
                    val elements = if (showMasterSp) {
                        masterData?.decorativeElements.orEmpty() +
                            layoutData?.decorativeElements.orEmpty() +
                            slideElements
                    } else {
                        slideElements
                    }

                    PptxSlide(
                        slideNumber = idx + 1,
                        background = slideBg,
                        elements = elements,
                        speakerNotes = notesText
                    )
                }

                if (truncatedSlides) {
                    unsupported.add("slides beyond $MAX_SLIDES omitted")
                }
                if (parseDownscaledMedia.get()?.get(0) == true) {
                    unsupported.add("large images scaled for memory safety")
                }
                val warning = if (unsupported.isNotEmpty()) {
                    "Partial preview: ${unsupported.joinToString(", ")}."
                } else null

                PptxPresentation(
                    slideWidthEmu = slideW,
                    slideHeightEmu = slideH,
                    slides = slides,
                    warningMessage = warning
                )
            }
            if (useCache && result.slides.isNotEmpty()) {
                OfficeDocumentCache.putPptx(file, result)
            }
            com.example.core.PerformanceMonitor.recordCategoryMs(
                "office_parse_pptx",
                (System.nanoTime() - startNs) / 1_000_000L,
                slowThresholdMs = 500L
            )
            result
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            OfficeDocumentCache.invalidateFile(file)
            PptxPresentation(warningMessage = e.message ?: "Unable to parse PPTX file.")
        } finally {
            parseMediaBudgetUsed.remove()
            parseDownscaledMedia.remove()
        }
    }

    private fun collectUnsupportedSlideFeatures(slideXml: String, target: MutableSet<String>) {
        if (slideXml.contains("dgm:", ignoreCase = true) || slideXml.contains("diagram", ignoreCase = true)) {
            target.add("SmartArt diagrams")
        }
        if (slideXml.contains("videoFile", ignoreCase = true) || slideXml.contains("audioFile", ignoreCase = true)) {
            target.add("embedded audio/video")
        }
        if (slideXml.contains("oleObj", ignoreCase = true)) {
            target.add("embedded OLE objects")
        }
    }

    private fun parseSlideSize(zip: ZipFile): Pair<Long, Long> {
        val defaultW = 12_192_000L
        val defaultH = 6_858_000L
        val xml = readEntryText(zip, "ppt/presentation.xml") ?: return defaultW to defaultH
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser.name) == "sldSz") {
                    val cx = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: defaultW
                    val cy = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: defaultH
                    if (cx > 0 && cy > 0) return cx to cy
                }
                event = parser.next()
            }
        }
        return defaultW to defaultH
    }

    private fun resolveOrderedSlidePaths(zip: ZipFile): List<String> {
        val presRels = parseRelationships(zip, "ppt/_rels/presentation.xml.rels")
        val presXml = readEntryText(zip, "ppt/presentation.xml")
        val ordered = mutableListOf<String>()
        if (presXml != null && presRels.isNotEmpty()) {
            runCatching {
                val parser = newParser(presXml)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && localName(parser.name) == "sldId") {
                        val rId = (0 until parser.attributeCount)
                            .firstOrNull { localName(parser.getAttributeName(it)) == "id" && parser.getAttributeName(it).contains(':') }
                            ?.let { parser.getAttributeValue(it) }
                            ?: parser.getAttributeValue(null, "id")
                        val target = rId?.let { presRels[it] }
                        if (target != null) {
                            val normalized = normalizeZipPath("ppt", target)
                            if (zip.getEntry(normalized) != null) ordered.add(normalized)
                        }
                    }
                    event = parser.next()
                }
            }
        }
        if (ordered.isNotEmpty()) return ordered

        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        return zip.entries().asSequence()
            .map { it.name }
            .mapNotNull { name ->
                val num = slideRegex.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
                if (num != null) num to name else null
            }
            .sortedBy { it.first }
            .map { it.second }
            .toList()
    }

    private fun parseThemePalette(zip: ZipFile): PptxThemePalette {
        val themeEntry = zip.entries().asSequence()
            .map { it.name }
            .firstOrNull { it.matches(Regex("^ppt/theme/theme\\d+\\.xml$", RegexOption.IGNORE_CASE)) }
            ?: return PptxThemePalette()
        val xml = readEntryText(zip, themeEntry) ?: return PptxThemePalette()
        val colors = PptxThemePalette.defaultColors().toMutableMap()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var insideClrScheme = false
            var currentKey: String? = null
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "clrScheme" -> insideClrScheme = true
                            insideClrScheme && currentKey == null && tag in colors.keys -> currentKey = tag
                            insideClrScheme && currentKey != null && tag == "srgbClr" -> {
                                OfficeColorUtil.parseHexColor(parser.getAttributeValue(null, "val"))
                                    ?.let { colors[currentKey] = it }
                            }
                            insideClrScheme && currentKey != null && tag == "sysClr" -> {
                                val lastClr = parser.getAttributeValue(null, "lastClr")
                                OfficeColorUtil.parseHexColor(lastClr)?.let { colors[currentKey] = it }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = localName(parser.name)
                        if (tag == "clrScheme") insideClrScheme = false
                        else if (tag == currentKey) currentKey = null
                    }
                }
                event = parser.next()
            }
        }
        return PptxThemePalette(colors)
    }

    private fun extractBackground(
        xml: String,
        theme: PptxThemePalette,
        zip: ZipFile,
        baseDir: String,
        rels: Map<String, String>,
        bitmapCache: MutableMap<String, Bitmap>
    ): PptxBackground? {
        var solid: Int? = null
        var gradFirst: Int? = null
        var gradLast: Int? = null
        var bgImg: Bitmap? = null

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var bgDepth = -1
            var insideGrad = false
            var insideSolid = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        if (bgDepth == -1) {
                            if (tag == "bg") bgDepth = parser.depth
                        } else {
                            when (tag) {
                                "solidFill" -> insideSolid = true
                                "gradFill" -> insideGrad = true
                                "srgbClr", "schemeClr" -> {
                                    val c = resolveColorFromTag(parser, theme)
                                    if (c != null) {
                                        if (insideGrad) {
                                            if (gradFirst == null) gradFirst = c else gradLast = c
                                        } else if (insideSolid && solid == null) {
                                            solid = c
                                        }
                                    }
                                }
                                "blip" -> {
                                    val rId = getEmbedAttr(parser)
                                    val target = rId?.let { rels[it] }
                                    if (target != null) {
                                        bgImg = decodeZipBitmap(zip, normalizeZipPath(baseDir, target), bitmapCache)
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (bgDepth != -1) {
                            val tag = localName(parser.name)
                            when {
                                tag == "bg" && parser.depth == bgDepth -> break
                                tag == "solidFill" -> insideSolid = false
                                tag == "gradFill" -> insideGrad = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        if (solid == null && gradFirst == null && bgImg == null) return null
        return PptxBackground(
            solidColor = gradFirst ?: solid ?: theme.resolve("bg1") ?: AndroidColor.WHITE,
            gradientEndColor = gradLast,
            imageBitmap = bgImg
        )
    }

    private data class TextLevelStyle(
        val fontSizePt: Float? = null,
        val colorArgb: Int? = null,
        val align: OfficeTextAlign? = null,
        val isRtl: Boolean? = null
    )

    private data class PlaceholderTemplate(
        val type: String?,
        val idx: String?,
        val xfrm: XfrmData? = null,
        val kind: PptxShapeKind = PptxShapeKind.RECT,
        val fillColor: Int? = null,
        val strokeColor: Int? = null,
        val strokeWidthPt: Float = 0f,
        val verticalAlign: String? = null,
        val levelStyles: Map<Int, TextLevelStyle> = emptyMap()
    )

    private data class MasterOrLayoutData(
        val background: PptxBackground? = null,
        val decorativeElements: List<PptxSlideElement> = emptyList(),
        val placeholders: List<PlaceholderTemplate> = emptyList(),
        val titleStyles: Map<Int, TextLevelStyle> = emptyMap(),
        val bodyStyles: Map<Int, TextLevelStyle> = emptyMap(),
        val otherStyles: Map<Int, TextLevelStyle> = emptyMap()
    )

    private fun parseShowMasterShapes(slideXml: String): Boolean {
        runCatching {
            val parser = newParser(slideXml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser.name) == "sld") {
                    val raw = parser.getAttributeValue(null, "showMasterSp")
                    return raw != "0" && !raw.equals("false", ignoreCase = true)
                }
                event = parser.next()
            }
        }
        return true
    }

    private fun resolvePlaceholderTemplate(
        type: String?,
        idx: String?,
        layoutData: MasterOrLayoutData?,
        masterData: MasterOrLayoutData?
    ): PlaceholderTemplate? {
        fun findIn(list: List<PlaceholderTemplate>): PlaceholderTemplate? {
            if (list.isEmpty()) return null
            if (!type.isNullOrBlank() && !idx.isNullOrBlank()) {
                list.firstOrNull { it.type == type && it.idx == idx }?.let { return it }
            }
            if (!type.isNullOrBlank()) {
                list.firstOrNull { it.type == type }?.let { return it }
                val alt = when (type) {
                    "ctrTitle" -> "title"
                    "subTitle" -> "body"
                    else -> null
                }
                if (alt != null) {
                    list.firstOrNull { it.type == alt }?.let { return it }
                }
            }
            if (!idx.isNullOrBlank()) {
                list.firstOrNull { it.idx == idx }?.let { return it }
            }
            return null
        }
        return findIn(layoutData?.placeholders.orEmpty()) ?: findIn(masterData?.placeholders.orEmpty())
    }

    private fun mergeLevelStyles(
        masterTxStyles: Map<Int, TextLevelStyle>,
        masterPhStyles: Map<Int, TextLevelStyle>,
        layoutPhStyles: Map<Int, TextLevelStyle>,
        shapeStyles: Map<Int, TextLevelStyle>
    ): Map<Int, TextLevelStyle> {
        val merged = mutableMapOf<Int, TextLevelStyle>()
        for (source in listOf(masterTxStyles, masterPhStyles, layoutPhStyles, shapeStyles)) {
            source.forEach { (lvl, s) ->
                val cur = merged[lvl]
                merged[lvl] = TextLevelStyle(
                    fontSizePt = s.fontSizePt ?: cur?.fontSizePt,
                    colorArgb = s.colorArgb ?: cur?.colorArgb,
                    align = s.align ?: cur?.align,
                    isRtl = s.isRtl ?: cur?.isRtl
                )
            }
        }
        return merged
    }

    private fun parseMasterOrLayoutData(
        xml: String,
        slideW: Float,
        slideH: Float,
        theme: PptxThemePalette,
        rels: Map<String, String>,
        zip: ZipFile,
        baseDir: String,
        bitmapCache: MutableMap<String, Bitmap>
    ): MasterOrLayoutData {
        val bg = extractBackground(xml, theme, zip, baseDir, rels, bitmapCache)
        val decor = mutableListOf<PptxSlideElement>()
        val placeholders = mutableListOf<PlaceholderTemplate>()
        var titleStyles: Map<Int, TextLevelStyle> = emptyMap()
        var bodyStyles: Map<Int, TextLevelStyle> = emptyMap()
        var otherStyles: Map<Int, TextLevelStyle> = emptyMap()

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            data class GroupTransform(
                val x: Float, val y: Float, val w: Float, val h: Float,
                val chX: Float, val chY: Float, val chW: Float, val chH: Float,
                val rotDeg: Float = 0f
            )
            val groupStack = ArrayDeque<GroupTransform>()
            var grpSpPrDepth = -1
            var inTxStyles = false

            fun mapRect(x: Float, y: Float, w: Float, h: Float): PptxRectNorm {
                var mx = x
                var my = y
                var mw = w
                var mh = h
                for (g in groupStack.reversed()) {
                    val sx = if (g.chW > 0f) g.w / g.chW else 1f
                    val sy = if (g.chH > 0f) g.h / g.chH else 1f
                    mx = g.x + (mx - g.chX) * sx
                    my = g.y + (my - g.chY) * sy
                    mw *= sx
                    mh *= sy
                }
                return PptxRectNorm(
                    x = (mx / slideW).coerceIn(-0.2f, 1.2f),
                    y = (my / slideH).coerceIn(-0.2f, 1.2f),
                    w = (mw / slideW).coerceIn(0f, 1.5f),
                    h = (mh / slideH).coerceIn(0f, 1.5f)
                )
            }

            fun totalGroupRotDeg(): Float = groupStack.sumOf { it.rotDeg.toDouble() }.toFloat()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localName(parser.name)) {
                            "txStyles" -> inTxStyles = true
                            "titleStyle" -> if (inTxStyles) titleStyles = parseLevelStylesBlock(parser, theme, "titleStyle")
                            "bodyStyle" -> if (inTxStyles) bodyStyles = parseLevelStylesBlock(parser, theme, "bodyStyle")
                            "otherStyle" -> if (inTxStyles) otherStyles = parseLevelStylesBlock(parser, theme, "otherStyle")
                            "grpSp" -> groupStack.addLast(GroupTransform(0f, 0f, slideW, slideH, 0f, 0f, slideW, slideH))
                            "grpSpPr" -> grpSpPrDepth = parser.depth
                            "xfrm" -> if (grpSpPrDepth > 0 && groupStack.isNotEmpty()) {
                                val parsed = parseXfrm(parser)
                                groupStack.removeLast()
                                groupStack.addLast(
                                    GroupTransform(
                                        parsed.x, parsed.y, parsed.w, parsed.h,
                                        parsed.chX, parsed.chY, parsed.chW, parsed.chH,
                                        parsed.rotDeg
                                    )
                                )
                            }
                            "sp", "cxnSp" -> {
                                val outcome = parseShapeOrPlaceholder(
                                    parser = parser,
                                    theme = theme,
                                    mapRect = ::mapRect,
                                    groupRotDeg = totalGroupRotDeg(),
                                    layoutData = null,
                                    masterData = null
                                )
                                if (outcome.placeholderTemplate != null) {
                                    placeholders.add(outcome.placeholderTemplate)
                                } else {
                                    outcome.shape?.let { decor.add(it) }
                                }
                            }
                            "pic" -> parseImageElement(
                                parser, rels, zip, bitmapCache, ::mapRect, totalGroupRotDeg(), baseDir
                            )?.let { decor.add(it) }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "txStyles" -> inTxStyles = false
                            tag == "grpSpPr" && parser.depth == grpSpPrDepth -> grpSpPrDepth = -1
                            tag == "grpSp" && groupStack.isNotEmpty() -> groupStack.removeLast()
                        }
                    }
                }
                event = parser.next()
            }
        }

        return MasterOrLayoutData(
            background = bg,
            decorativeElements = decor,
            placeholders = placeholders,
            titleStyles = titleStyles,
            bodyStyles = bodyStyles,
            otherStyles = otherStyles
        )
    }

    private fun parseLevelStylesBlock(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        endTag: String
    ): Map<Int, TextLevelStyle> {
        val startDepth = parser.depth
        val map = mutableMapOf<Int, TextLevelStyle>()
        var currentLevel = -1
        var align: OfficeTextAlign? = null
        var isRtl: Boolean? = null
        var fontSizePt: Float? = null
        var colorArgb: Int? = null
        var inDefRPr = false
        var inSolidFill = false

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth && localName(parser.name) == endTag) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag.matches(Regex("lvl[1-9]pPr")) -> {
                            currentLevel = (tag[3] - '1').coerceIn(0, 8)
                            align = when (parser.getAttributeValue(null, "algn")) {
                                "ctr" -> OfficeTextAlign.CENTER
                                "r" -> OfficeTextAlign.END
                                "l" -> OfficeTextAlign.START
                                "just" -> OfficeTextAlign.JUSTIFY
                                else -> null
                            }
                            isRtl = parser.getAttributeValue(null, "rtl")?.let { it == "1" || it == "true" }
                            fontSizePt = null
                            colorArgb = null
                        }
                        currentLevel >= 0 && tag == "defRPr" -> {
                            inDefRPr = true
                            parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let {
                                fontSizePt = (it / 100f).coerceIn(7f, 72f)
                            }
                        }
                        inDefRPr && tag == "solidFill" -> inSolidFill = true
                        inDefRPr && inSolidFill && (tag == "srgbClr" || tag == "schemeClr") -> {
                            resolveColorFromTag(parser, theme)?.let { colorArgb = it }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "solidFill" -> inSolidFill = false
                        tag == "defRPr" -> { inDefRPr = false; inSolidFill = false }
                        currentLevel >= 0 && tag.matches(Regex("lvl[1-9]pPr")) -> {
                            map[currentLevel] = TextLevelStyle(
                                fontSizePt = fontSizePt,
                                colorArgb = colorArgb,
                                align = align,
                                isRtl = isRtl
                            )
                            currentLevel = -1
                        }
                    }
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseSlideElements(
        xml: String,
        slideW: Float,
        slideH: Float,
        theme: PptxThemePalette,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        layoutData: MasterOrLayoutData? = null,
        masterData: MasterOrLayoutData? = null
    ): List<PptxSlideElement> {
        val elements = mutableListOf<PptxSlideElement>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            data class GroupTransform(
                val x: Float, val y: Float, val w: Float, val h: Float,
                val chX: Float, val chY: Float, val chW: Float, val chH: Float,
                val rotDeg: Float = 0f
            )
            val groupStack = ArrayDeque<GroupTransform>()
            var grpSpPrDepth = -1

            fun mapRect(x: Float, y: Float, w: Float, h: Float): PptxRectNorm {
                var mx = x
                var my = y
                var mw = w
                var mh = h
                for (g in groupStack.reversed()) {
                    val sx = if (g.chW > 0f) g.w / g.chW else 1f
                    val sy = if (g.chH > 0f) g.h / g.chH else 1f
                    mx = g.x + (mx - g.chX) * sx
                    my = g.y + (my - g.chY) * sy
                    mw *= sx
                    mh *= sy
                }
                return PptxRectNorm(
                    x = (mx / slideW).coerceIn(-0.2f, 1.2f),
                    y = (my / slideH).coerceIn(-0.2f, 1.2f),
                    w = (mw / slideW).coerceIn(0f, 1.5f),
                    h = (mh / slideH).coerceIn(0f, 1.5f)
                )
            }

            fun totalGroupRotDeg(): Float = groupStack.sumOf { it.rotDeg.toDouble() }.toFloat()

            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (localName(parser.name)) {
                        "grpSp" -> {
                            groupStack.addLast(GroupTransform(0f, 0f, slideW, slideH, 0f, 0f, slideW, slideH))
                        }
                        "grpSpPr" -> grpSpPrDepth = parser.depth
                        "xfrm" -> {
                            if (grpSpPrDepth > 0 && groupStack.isNotEmpty()) {
                                val parsed = parseXfrm(parser)
                                groupStack.removeLast()
                                groupStack.addLast(
                                    GroupTransform(
                                        x = parsed.x, y = parsed.y, w = parsed.w, h = parsed.h,
                                        chX = parsed.chX, chY = parsed.chY, chW = parsed.chW, chH = parsed.chH,
                                        rotDeg = parsed.rotDeg
                                    )
                                )
                            }
                        }
                        "sp", "cxnSp" -> {
                            parseShapeElement(
                                parser = parser,
                                theme = theme,
                                mapRect = ::mapRect,
                                groupRotDeg = totalGroupRotDeg(),
                                layoutData = layoutData,
                                masterData = masterData
                            )?.let { elements.add(it) }
                        }
                        "pic" -> {
                            parseImageElement(
                                parser = parser,
                                rels = rels,
                                zip = zip,
                                bitmapCache = bitmapCache,
                                mapRect = ::mapRect,
                                groupRotDeg = totalGroupRotDeg()
                            )?.let { elements.add(it) }
                        }
                        "graphicFrame" -> {
                            parseGraphicFrameElement(parser, theme, rels, zip, ::mapRect)?.let { elements.add(it) }
                        }
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    val tag = localName(parser.name)
                    if (tag == "grpSpPr" && parser.depth == grpSpPrDepth) {
                        grpSpPrDepth = -1
                    } else if (tag == "grpSp") {
                        if (groupStack.isNotEmpty()) groupStack.removeLast()
                    }
                }
                event = parser.next()
            }
        }
        return elements
    }

    private data class XfrmData(
        val x: Float = 0f, val y: Float = 0f, val w: Float = 0f, val h: Float = 0f,
        val chX: Float = 0f, val chY: Float = 0f, val chW: Float = 0f, val chH: Float = 0f,
        val rotDeg: Float = 0f,
        val flipH: Boolean = false,
        val flipV: Boolean = false
    )

    private fun parseXfrm(parser: XmlPullParser): XfrmData {
        val startDepth = parser.depth
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f
        var chX = 0f
        var chY = 0f
        var chW = 0f
        var chH = 0f
        val rotRaw = parser.getAttributeValue(null, "rot")?.toFloatOrNull() ?: 0f
        val rotDeg = rotRaw / 60_000f
        val flipH = parser.getAttributeValue(null, "flipH") == "1"
        val flipV = parser.getAttributeValue(null, "flipV") == "1"

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "off" -> {
                        x = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                        y = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                    }
                    "ext" -> {
                        w = parser.getAttributeValue(null, "cx")?.toFloatOrNull() ?: 0f
                        h = parser.getAttributeValue(null, "cy")?.toFloatOrNull() ?: 0f
                    }
                    "chOff" -> {
                        chX = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                        chY = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                    }
                    "chExt" -> {
                        chW = parser.getAttributeValue(null, "cx")?.toFloatOrNull() ?: 0f
                        chH = parser.getAttributeValue(null, "cy")?.toFloatOrNull() ?: 0f
                    }
                }
            }
            event = parser.next()
        }
        return XfrmData(x, y, w, h, chX, chY, chW, chH, rotDeg, flipH, flipV)
    }

    private data class ShapeParseOutcome(
        val shape: PptxSlideElement.Shape?,
        val placeholderTemplate: PlaceholderTemplate?
    )

    private fun parseShapeElement(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        mapRect: (Float, Float, Float, Float) -> PptxRectNorm,
        groupRotDeg: Float = 0f,
        layoutData: MasterOrLayoutData? = null,
        masterData: MasterOrLayoutData? = null
    ): PptxSlideElement.Shape? =
        parseShapeOrPlaceholder(parser, theme, mapRect, groupRotDeg, layoutData, masterData).shape

    private fun parseShapeOrPlaceholder(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        mapRect: (Float, Float, Float, Float) -> PptxRectNorm,
        groupRotDeg: Float = 0f,
        layoutData: MasterOrLayoutData? = null,
        masterData: MasterOrLayoutData? = null
    ): ShapeParseOutcome {
        val startDepth = parser.depth
        var xfrm: XfrmData? = null
        var shapeKind = if (localName(parser.name) == "cxnSp") PptxShapeKind.LINE else PptxShapeKind.RECT
        var cornerRadiusRatio = 0.14f
        var hasHeadArrow = false
        var hasTailArrow = false
        var fillColor: Int? = null
        var gradFirstColor: Int? = null
        var gradEndColor: Int? = null
        var noFill = false
        var strokeColor: Int? = null
        var strokeWidthPt = 0f
        var noLine = false
        var verticalCenter = false
        var verticalAlign: String? = null
        var insetLeftPt = 7.2f
        var insetTopPt = 3.6f
        var insetRightPt = 7.2f
        var insetBottomPt = 3.6f
        var fontScale = 1f
        var lineSpacingReduction = 0f
        var wrapText = true
        var placeholderType: String? = null
        var placeholderIdx: String? = null
        var hasPlaceholder = false
        val paragraphs = mutableListOf<PptxParagraph>()

        var styleFillColor: Int? = null
        var styleStrokeColor: Int? = null
        var styleFontColor: Int? = null
        var styleLnIdx = 0
        var styleFillIdx = 0

        var inSpPr = false
        var inStyle = false
        var inStyleLnRef = false
        var inStyleFillRef = false
        var inStyleFontRef = false
        var inLn = false
        var inSolidFill = false
        var inGradFill = false
        var inTxBody = false
        var inLstStyle = false
        var inBodyPr = false
        var inLstSolidFill = false
        var defaultFontPt = 18f
        val shapeLevelStyles = mutableMapOf<Int, TextLevelStyle>()
        var currentLstLevel = -1
        var lstAlign: OfficeTextAlign? = null
        var lstRtl: Boolean? = null
        var lstSizePt: Float? = null
        var lstColorArgb: Int? = null
        var autoNumCounter = 1
        var lastAutoNumType: String? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "ph" && !inTxBody && !inSpPr -> {
                            hasPlaceholder = true
                            placeholderType = parser.getAttributeValue(null, "type") ?: "body"
                            placeholderIdx = parser.getAttributeValue(null, "idx")
                            defaultFontPt = when (placeholderType) {
                                "title", "ctrTitle" -> 36f
                                "subTitle" -> 22f
                                "ftr", "dt", "sldNum" -> 11f
                                else -> 18f
                            }
                        }
                        tag == "spPr" -> inSpPr = true
                        tag == "style" -> inStyle = true
                        inStyle && tag == "lnRef" -> {
                            inStyleLnRef = true
                            styleLnIdx = parser.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                        }
                        inStyle && tag == "fillRef" -> {
                            inStyleFillRef = true
                            styleFillIdx = parser.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                        }
                        inStyle && tag == "fontRef" -> inStyleFontRef = true
                        inStyle && (tag == "srgbClr" || tag == "schemeClr") -> {
                            resolveColorFromTag(parser, theme)?.let { c ->
                                when {
                                    inStyleLnRef && styleLnIdx > 0 -> styleStrokeColor = c
                                    inStyleFillRef && styleFillIdx > 0 -> styleFillColor = c
                                    inStyleFontRef -> styleFontColor = c
                                }
                            }
                        }
                        tag == "txBody" -> inTxBody = true
                        inTxBody && tag == "lstStyle" -> inLstStyle = true
                        inTxBody && tag == "bodyPr" -> {
                            inBodyPr = true
                            val anchor = parser.getAttributeValue(null, "anchor")
                            if (anchor == "ctr" || anchor == "mid") {
                                verticalCenter = true
                                verticalAlign = "ctr"
                            } else if (anchor == "b") {
                                verticalAlign = "b"
                            } else if (anchor == "t") {
                                verticalAlign = "t"
                            }
                            parser.getAttributeValue(null, "lIns")?.toFloatOrNull()?.let {
                                insetLeftPt = (it / 12_700f).coerceIn(0f, 72f)
                            }
                            parser.getAttributeValue(null, "tIns")?.toFloatOrNull()?.let {
                                insetTopPt = (it / 12_700f).coerceIn(0f, 72f)
                            }
                            parser.getAttributeValue(null, "rIns")?.toFloatOrNull()?.let {
                                insetRightPt = (it / 12_700f).coerceIn(0f, 72f)
                            }
                            parser.getAttributeValue(null, "bIns")?.toFloatOrNull()?.let {
                                insetBottomPt = (it / 12_700f).coerceIn(0f, 72f)
                            }
                            if (parser.getAttributeValue(null, "wrap") == "none") {
                                wrapText = false
                            }
                        }
                        inBodyPr && tag == "normAutofit" -> {
                            parser.getAttributeValue(null, "fontScale")?.toFloatOrNull()?.let {
                                fontScale = (it / 100_000f).coerceIn(0.4f, 1.0f)
                            }
                            parser.getAttributeValue(null, "lnSpcReduction")?.toFloatOrNull()?.let {
                                lineSpacingReduction = (it / 100_000f).coerceIn(0f, 0.5f)
                            }
                        }
                        inTxBody && inLstStyle && tag.matches(Regex("lvl[1-9]pPr")) -> {
                            currentLstLevel = (tag[3] - '1').coerceIn(0, 8)
                            lstAlign = when (parser.getAttributeValue(null, "algn")) {
                                "ctr" -> OfficeTextAlign.CENTER
                                "r" -> OfficeTextAlign.END
                                "l" -> OfficeTextAlign.START
                                "just" -> OfficeTextAlign.JUSTIFY
                                else -> null
                            }
                            lstRtl = parser.getAttributeValue(null, "rtl")?.let { it == "1" || it == "true" }
                            lstSizePt = null
                            lstColorArgb = null
                        }
                        inTxBody && inLstStyle && currentLstLevel >= 0 && tag == "defRPr" -> {
                            parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let {
                                val pt = (it / 100f).coerceIn(7f, 72f)
                                lstSizePt = pt
                                if (currentLstLevel == 0) defaultFontPt = pt
                            }
                        }
                        inTxBody && inLstStyle && currentLstLevel >= 0 && tag == "solidFill" -> {
                            inLstSolidFill = true
                        }
                        inTxBody && inLstStyle && inLstSolidFill && (tag == "srgbClr" || tag == "schemeClr") -> {
                            resolveColorFromTag(parser, theme)?.let { lstColorArgb = it }
                        }
                        inTxBody && !inLstStyle && tag == "p" -> {
                            val phLayout = if (hasPlaceholder) resolvePlaceholderTemplate(placeholderType, placeholderIdx, layoutData, null) else null
                            val phMaster = if (hasPlaceholder) resolvePlaceholderTemplate(placeholderType, placeholderIdx, null, masterData) else null
                            val txStyles = when (placeholderType) {
                                "title", "ctrTitle" -> masterData?.titleStyles.orEmpty()
                                "subTitle", "body" -> masterData?.bodyStyles.orEmpty()
                                "ftr", "dt", "sldNum" -> masterData?.otherStyles.orEmpty()
                                else -> emptyMap()
                            }
                            val effectiveLevelStyles = mergeLevelStyles(
                                masterTxStyles = txStyles,
                                masterPhStyles = phMaster?.levelStyles.orEmpty(),
                                layoutPhStyles = phLayout?.levelStyles.orEmpty(),
                                shapeStyles = shapeLevelStyles
                            )
                            val parsed = parseParagraphWithMeta(
                                parser = parser,
                                theme = theme,
                                defaultFontPt = effectiveLevelStyles[0]?.fontSizePt ?: defaultFontPt,
                                levelStyles = effectiveLevelStyles,
                                fallbackFontColor = styleFontColor,
                                autoNumIndex = autoNumCounter,
                                previousAutoNumType = lastAutoNumType
                            )
                            if (parsed.autoNumType != null) {
                                autoNumCounter = if (parsed.autoNumType == lastAutoNumType) autoNumCounter + 1 else 2
                                lastAutoNumType = parsed.autoNumType
                            } else {
                                autoNumCounter = 1
                                lastAutoNumType = null
                            }
                            parsed.paragraph?.let { paragraphs.add(it) }
                        }
                        inSpPr && tag == "xfrm" -> xfrm = parseXfrm(parser)
                        inSpPr && tag == "prstGeom" -> {
                            shapeKind = when (parser.getAttributeValue(null, "prst")) {
                                "roundRect", "snipRoundRect" -> PptxShapeKind.ROUND_RECT
                                "ellipse" -> PptxShapeKind.ELLIPSE
                                "line", "straightConnector1", "bentConnector3", "curvedConnector3" -> PptxShapeKind.LINE
                                "triangle", "rtTriangle" -> PptxShapeKind.TRIANGLE
                                "diamond" -> PptxShapeKind.DIAMOND
                                "rightArrow", "notchedRightArrow", "chevron" -> PptxShapeKind.RIGHT_ARROW
                                "leftArrow" -> PptxShapeKind.LEFT_ARROW
                                "upArrow" -> PptxShapeKind.UP_ARROW
                                "downArrow" -> PptxShapeKind.DOWN_ARROW
                                "rect", null -> PptxShapeKind.RECT
                                else -> PptxShapeKind.OTHER
                            }
                        }
                        inSpPr && tag == "gd" -> {
                            if (parser.getAttributeValue(null, "name") == "adj") {
                                val rawAdj = parser.getAttributeValue(null, "fmla")?.removePrefix("val ")?.toFloatOrNull()
                                if (rawAdj != null) {
                                    cornerRadiusRatio = (rawAdj / 100_000f).coerceIn(0f, 0.5f)
                                }
                            }
                        }
                        inSpPr && tag == "ln" -> {
                            inLn = true
                            val wEmu = parser.getAttributeValue(null, "w")?.toFloatOrNull()
                            strokeWidthPt = if (wEmu != null) (wEmu / 12_700f).coerceIn(0.5f, 8f) else 1f
                        }
                        inSpPr && inLn && tag == "headEnd" -> {
                            val type = parser.getAttributeValue(null, "type")
                            if (!type.isNullOrBlank() && type != "none") hasHeadArrow = true
                        }
                        inSpPr && inLn && tag == "tailEnd" -> {
                            val type = parser.getAttributeValue(null, "type")
                            if (!type.isNullOrBlank() && type != "none") hasTailArrow = true
                        }
                        inSpPr && tag == "noFill" -> {
                            if (inLn) noLine = true else noFill = true
                        }
                        inSpPr && tag == "solidFill" -> inSolidFill = true
                        inSpPr && !inLn && tag == "gradFill" -> inGradFill = true
                        inSpPr && (inSolidFill || inGradFill) && (tag == "srgbClr" || tag == "schemeClr") -> {
                            val c = resolveColorFromTag(parser, theme)
                            if (c != null) {
                                when {
                                    inLn -> strokeColor = c
                                    inGradFill -> {
                                        if (gradFirstColor == null) gradFirstColor = c else gradEndColor = c
                                    }
                                    inSolidFill -> fillColor = c
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "spPr" -> { inSpPr = false; inLn = false; inSolidFill = false; inGradFill = false }
                        tag == "style" -> { inStyle = false; inStyleLnRef = false; inStyleFillRef = false; inStyleFontRef = false }
                        tag == "lnRef" -> inStyleLnRef = false
                        tag == "fillRef" -> inStyleFillRef = false
                        tag == "fontRef" -> inStyleFontRef = false
                        tag == "ln" -> inLn = false
                        tag == "solidFill" -> {
                            inSolidFill = false
                            inLstSolidFill = false
                        }
                        tag == "gradFill" -> inGradFill = false
                        tag == "bodyPr" -> inBodyPr = false
                        inTxBody && inLstStyle && currentLstLevel >= 0 && tag.matches(Regex("lvl[1-9]pPr")) -> {
                            shapeLevelStyles[currentLstLevel] = TextLevelStyle(
                                fontSizePt = lstSizePt,
                                colorArgb = lstColorArgb,
                                align = lstAlign,
                                isRtl = lstRtl
                            )
                            currentLstLevel = -1
                        }
                        tag == "lstStyle" -> { inLstStyle = false; inLstSolidFill = false }
                        tag == "txBody" -> inTxBody = false
                    }
                }
            }
            event = parser.next()
        }

        val inheritedPh = if (hasPlaceholder) {
            resolvePlaceholderTemplate(placeholderType, placeholderIdx, layoutData, masterData)
        } else null
        val masterPhFallback = if (hasPlaceholder) {
            resolvePlaceholderTemplate(placeholderType, placeholderIdx, null, masterData)
        } else null

        val effectiveXfrm = xfrm ?: inheritedPh?.xfrm ?: masterPhFallback?.xfrm
        val finalVerticalAlign = verticalAlign ?: inheritedPh?.verticalAlign ?: masterPhFallback?.verticalAlign ?: "t"
        val finalFill = if (noFill) null else (fillColor ?: gradFirstColor ?: styleFillColor ?: inheritedPh?.fillColor)
        val finalGradEnd = if (noFill || fillColor != null) null else gradEndColor
        val finalStroke = if (noLine) null else (strokeColor ?: styleStrokeColor ?: inheritedPh?.strokeColor)
        val finalStrokeWidth = when {
            finalStroke == null -> 0f
            strokeColor != null -> strokeWidthPt.coerceAtLeast(0.75f)
            styleStrokeColor != null -> 1f
            else -> inheritedPh?.strokeWidthPt ?: 0.75f
        }

        val template = if (hasPlaceholder) {
            PlaceholderTemplate(
                type = placeholderType,
                idx = placeholderIdx,
                xfrm = xfrm,
                kind = shapeKind,
                fillColor = finalFill,
                strokeColor = finalStroke,
                strokeWidthPt = finalStrokeWidth,
                verticalAlign = verticalAlign,
                levelStyles = shapeLevelStyles
            )
        } else null

        val xf = effectiveXfrm ?: return ShapeParseOutcome(null, template)
        if (xf.w <= 0f && xf.h <= 0f) return ShapeParseOutcome(null, template)

        val safeW = if (shapeKind == PptxShapeKind.LINE && xf.w <= 0f) maxOf(finalStrokeWidth * 12_700f, 38_100f) else xf.w
        val safeH = if (shapeKind == PptxShapeKind.LINE && xf.h <= 0f) maxOf(finalStrokeWidth * 12_700f, 38_100f) else xf.h
        if (safeW <= 0f || safeH <= 0f) return ShapeParseOutcome(null, template)
        if (finalFill == null && finalStroke == null && paragraphs.isEmpty()) return ShapeParseOutcome(null, template)

        val combinedRotDeg = xf.rotDeg + groupRotDeg
        val shape = PptxSlideElement.Shape(
            bounds = mapRect(xf.x, xf.y, safeW, safeH),
            kind = shapeKind,
            fillColorArgb = finalFill,
            gradientEndColorArgb = finalGradEnd,
            strokeColorArgb = finalStroke,
            strokeWidthPt = finalStrokeWidth,
            paragraphs = paragraphs,
            verticalCenter = verticalCenter || finalVerticalAlign == "ctr",
            verticalAlign = finalVerticalAlign,
            insetLeftPt = insetLeftPt,
            insetTopPt = insetTopPt,
            insetRightPt = insetRightPt,
            insetBottomPt = insetBottomPt,
            fontScale = fontScale,
            lineSpacingReduction = lineSpacingReduction,
            wrapText = wrapText,
            rotationDeg = if (abs(combinedRotDeg) > 0.5f) combinedRotDeg else 0f,
            hasHeadArrow = hasHeadArrow,
            hasTailArrow = hasTailArrow,
            cornerRadiusRatio = cornerRadiusRatio,
            flipH = xf.flipH,
            flipV = xf.flipV
        )
        return ShapeParseOutcome(shape, template)
    }

    private fun parseImageElement(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        mapRect: (Float, Float, Float, Float) -> PptxRectNorm,
        groupRotDeg: Float = 0f,
        baseDir: String = "ppt/slides"
    ): PptxSlideElement.Image? {
        val startDepth = parser.depth
        var xfrm: XfrmData? = null
        var embedId: String? = null
        var cropL = 0f
        var cropT = 0f
        var cropR = 0f
        var cropB = 0f

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "xfrm" -> xfrm = parseXfrm(parser)
                    "blip" -> if (embedId == null) embedId = getEmbedAttr(parser)
                    "srcRect" -> {
                        cropL = ((parser.getAttributeValue(null, "l")?.toFloatOrNull() ?: 0f) / 100_000f).coerceIn(0f, 0.45f)
                        cropT = ((parser.getAttributeValue(null, "t")?.toFloatOrNull() ?: 0f) / 100_000f).coerceIn(0f, 0.45f)
                        cropR = ((parser.getAttributeValue(null, "r")?.toFloatOrNull() ?: 0f) / 100_000f).coerceIn(0f, 0.45f)
                        cropB = ((parser.getAttributeValue(null, "b")?.toFloatOrNull() ?: 0f) / 100_000f).coerceIn(0f, 0.45f)
                    }
                }
            }
            event = parser.next()
        }

        val xf = xfrm ?: return null
        if (xf.w <= 0f || xf.h <= 0f) return null
        val target = embedId?.let { rels[it] } ?: return null
        val decoded = decodeZipBitmap(zip, normalizeZipPath(baseDir, target), bitmapCache) ?: return null
        val finalBitmap = if (cropL + cropR > 0.01f || cropT + cropB > 0.01f) {
            val cw = decoded.width
            val ch = decoded.height
            val sx = (cw * cropL).toInt().coerceIn(0, (cw - 2).coerceAtLeast(0))
            val sy = (ch * cropT).toInt().coerceIn(0, (ch - 2).coerceAtLeast(0))
            val sw = (cw * (1f - cropL - cropR)).toInt().coerceIn(1, (cw - sx).coerceAtLeast(1))
            val sh = (ch * (1f - cropT - cropB)).toInt().coerceIn(1, (ch - sy).coerceAtLeast(1))
            runCatching { Bitmap.createBitmap(decoded, sx, sy, sw, sh) }.getOrDefault(decoded)
        } else {
            decoded
        }
        val combinedRot = xf.rotDeg + groupRotDeg
        return PptxSlideElement.Image(
            bounds = mapRect(xf.x, xf.y, xf.w, xf.h),
            bitmap = finalBitmap,
            rotationDeg = if (abs(combinedRot) > 0.5f) combinedRot else 0f,
            cropLeft = cropL,
            cropTop = cropT,
            cropRight = cropR,
            cropBottom = cropB,
            flipH = xf.flipH,
            flipV = xf.flipV
        )
    }

    private fun parseGraphicFrameElement(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        rels: Map<String, String>,
        zip: ZipFile,
        mapRect: (Float, Float, Float, Float) -> PptxRectNorm
    ): PptxSlideElement? {
        val startDepth = parser.depth
        var xfrm: XfrmData? = null
        val colWidths = mutableListOf<Float>()
        val rows = mutableListOf<List<PptxTableCell>>()
        var currentRow: MutableList<PptxTableCell>? = null
        var chartRelId: String? = null
        var firstRowHeader = false
        var bandedRows = false

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "xfrm" -> if (xfrm == null) xfrm = parseXfrm(parser)
                        "tblPr" -> {
                            firstRowHeader = parser.getAttributeValue(null, "firstRow") == "1" ||
                                parser.getAttributeValue(null, "firstRow").equals("true", ignoreCase = true)
                            bandedRows = parser.getAttributeValue(null, "bandRow") == "1" ||
                                parser.getAttributeValue(null, "bandRow").equals("true", ignoreCase = true)
                        }
                        "gridCol" -> {
                            colWidths.add(parser.getAttributeValue(null, "w")?.toFloatOrNull()?.coerceAtLeast(1f) ?: 1f)
                        }
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            currentRow?.add(parseTableCell(parser, theme))
                        }
                        "chart" -> {
                            chartRelId = (0 until parser.attributeCount)
                                .firstOrNull { localName(parser.getAttributeName(it)) == "id" }
                                ?.let { parser.getAttributeValue(it) }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localName(parser.name) == "tr") {
                        currentRow?.let { if (it.isNotEmpty()) rows.add(it) }
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }

        val xf = xfrm ?: return null
        if (xf.w <= 0f || xf.h <= 0f) return null
        if (rows.isNotEmpty()) {
            val totalCol = colWidths.sum().takeIf { it > 0f } ?: 1f
            val weights = if (colWidths.isNotEmpty()) colWidths.map { it / totalCol } else emptyList()
            return PptxSlideElement.Table(
                bounds = mapRect(xf.x, xf.y, xf.w, xf.h),
                rows = rows,
                columnWeights = weights,
                firstRowHeader = firstRowHeader,
                bandedRows = bandedRows
            )
        }
        if (!chartRelId.isNullOrBlank()) {
            val target = rels[chartRelId]
            if (!target.isNullOrBlank()) {
                return parseChartPreview(zip, normalizeZipPath("ppt/slides", target), mapRect(xf.x, xf.y, xf.w, xf.h))
            }
        }
        return null
    }

    private fun parseChartPreview(
        zip: ZipFile,
        entryPath: String,
        bounds: PptxRectNorm
    ): PptxSlideElement.Chart? {
        val entry = zip.getEntry(entryPath) ?: return null
        val xml = runCatching { zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() } }
            .getOrNull() ?: return null
        var title = ""
        var chartKind = "BAR"
        var seriesName = ""
        val categories = mutableListOf<String>()
        val values = mutableListOf<Float>()

        runCatching {
            val parser = newParser(xml)
            var inTitle = false
            var inCat = false
            var inVal = false
            var inSeriesTx = false
            var inText = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localName(parser.name)) {
                            "barChart", "bar3DChart" -> chartKind = "BAR"
                            "lineChart", "line3DChart", "areaChart" -> chartKind = "LINE"
                            "pieChart", "pie3DChart", "doughnutChart" -> chartKind = "PIE"
                            "title" -> inTitle = true
                            "cat" -> inCat = true
                            "val" -> inVal = true
                            "tx" -> if (!inTitle && !inCat && !inVal) inSeriesTx = true
                            "t", "v" -> inText = true
                        }
                    }
                    XmlPullParser.TEXT -> if (inText) {
                        val txt = parser.text.orEmpty().trim()
                        if (txt.isNotEmpty()) {
                            when {
                                inTitle && title.length < 100 -> title = if (title.isEmpty()) txt else "$title $txt"
                                inSeriesTx && seriesName.isEmpty() -> seriesName = txt.take(60)
                                inCat && categories.size < 20 -> categories.add(txt.take(24))
                                inVal && values.size < 20 -> txt.toFloatOrNull()?.let { values.add(it) }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (localName(parser.name)) {
                            "title" -> inTitle = false
                            "cat" -> inCat = false
                            "val" -> inVal = false
                            "tx" -> inSeriesTx = false
                            "t", "v" -> inText = false
                        }
                    }
                }
                event = parser.next()
            }
        }

        if (values.isEmpty() && title.isBlank()) return null
        return PptxSlideElement.Chart(
            bounds = bounds,
            title = title,
            chartKind = chartKind,
            categories = categories,
            values = values,
            seriesName = seriesName
        )
    }

    private fun parseTableCell(parser: XmlPullParser, theme: PptxThemePalette): PptxTableCell {
        val startDepth = parser.depth
        val gridSpan = parser.getAttributeValue(null, "gridSpan")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val rowSpan = parser.getAttributeValue(null, "rowSpan")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val hMerge = parser.getAttributeValue(null, "hMerge") == "1" || parser.getAttributeValue(null, "hMerge") == "true"
        val vMerge = parser.getAttributeValue(null, "vMerge") == "1" || parser.getAttributeValue(null, "vMerge") == "true"
        val paragraphs = mutableListOf<PptxParagraph>()
        var fillColor: Int? = null
        var verticalAlign = "ctr"
        var inTcPr = false
        var inSolid = false

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "p" -> parseParagraph(parser, theme, 12f)?.let { paragraphs.add(it) }
                        "tcPr" -> {
                            inTcPr = true
                            val anchor = parser.getAttributeValue(null, "anchor")
                            if (anchor == "t" || anchor == "b" || anchor == "ctr") verticalAlign = anchor
                        }
                        "solidFill" -> if (inTcPr) inSolid = true
                        "srgbClr", "schemeClr" -> if (inTcPr && inSolid && fillColor == null) {
                            fillColor = resolveColorFromTag(parser, theme)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "solidFill" -> inSolid = false
                        "tcPr" -> { inTcPr = false; inSolid = false }
                    }
                }
            }
            event = parser.next()
        }
        return PptxTableCell(
            paragraphs = paragraphs,
            fillColorArgb = fillColor,
            borderColorArgb = AndroidColor.parseColor("#CBD5E1"),
            colSpan = gridSpan,
            rowSpan = rowSpan,
            isMergedContinuation = hMerge || vMerge,
            verticalAlign = verticalAlign
        )
    }

    private data class ParsedParagraphResult(
        val paragraph: PptxParagraph?,
        val autoNumType: String?
    )

    private fun parseParagraph(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        defaultFontPt: Float
    ): PptxParagraph? = parseParagraphWithMeta(
        parser = parser,
        theme = theme,
        defaultFontPt = defaultFontPt,
        levelStyles = emptyMap(),
        fallbackFontColor = null,
        autoNumIndex = 1,
        previousAutoNumType = null
    ).paragraph

    private fun formatAutoBullet(type: String, index: Int): String = when {
        type.startsWith("arabic", ignoreCase = true) -> "$index."
        type.startsWith("alphaLc", ignoreCase = true) -> "${('a'.code + ((index - 1) % 26)).toChar()}."
        type.startsWith("alphaUc", ignoreCase = true) -> "${('A'.code + ((index - 1) % 26)).toChar()}."
        else -> "$index."
    }

    private fun parseParagraphWithMeta(
        parser: XmlPullParser,
        theme: PptxThemePalette,
        defaultFontPt: Float,
        levelStyles: Map<Int, TextLevelStyle>,
        fallbackFontColor: Int?,
        autoNumIndex: Int,
        previousAutoNumType: String?
    ): ParsedParagraphResult {
        val startDepth = parser.depth
        val runs = mutableListOf<PptxTextRun>()
        var explicitAlign: OfficeTextAlign? = null
        var explicitRtl: Boolean? = null
        var bullet: String? = null
        var autoNumType: String? = null
        var indentLevel = 0
        var spaceBeforePt = 0f
        var spaceAfterPt = 2f
        var lineSpacingMultiplier = 1.18f
        var marginLeftPt = 0f
        var hangingIndentPt = 0f

        var inPPr = false
        var inSpcBef = false
        var inSpcAft = false
        var inLnSpc = false
        var inRun = false
        var inRPr = false
        var inSolidFill = false
        var inText = false
        var runText = StringBuilder()
        var pDefSizePt: Float? = null
        var pDefColor: Int? = null
        var inPDefRPr = false
        var runBold = false
        var runItalic = false
        var runUnderline = false
        var runStrike = false
        var runSizePt = defaultFontPt
        var runColor = theme.resolve("tx1") ?: AndroidColor.parseColor("#111827")
        var runFontFamily: String? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "pPr" -> {
                            inPPr = true
                            explicitAlign = when (parser.getAttributeValue(null, "algn")) {
                                "ctr" -> OfficeTextAlign.CENTER
                                "r" -> OfficeTextAlign.END
                                "l" -> OfficeTextAlign.START
                                "just" -> OfficeTextAlign.JUSTIFY
                                else -> null
                            }
                            explicitRtl = parser.getAttributeValue(null, "rtl")?.let { it == "1" || it == "true" }
                            indentLevel = parser.getAttributeValue(null, "lvl")?.toIntOrNull()?.coerceIn(0, 5) ?: 0
                            parser.getAttributeValue(null, "marL")?.toFloatOrNull()?.let {
                                marginLeftPt = (it / 12_700f).coerceIn(0f, 96f)
                            }
                            parser.getAttributeValue(null, "indent")?.toFloatOrNull()?.let {
                                if (it < 0f) hangingIndentPt = (-it / 12_700f).coerceIn(0f, 48f)
                            }
                        }
                        inPPr && tag == "spcBef" -> inSpcBef = true
                        inPPr && tag == "spcAft" -> inSpcAft = true
                        inPPr && tag == "lnSpc" -> inLnSpc = true
                        inPPr && tag == "spcPts" -> {
                            val pts = (parser.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100f
                            when {
                                inSpcBef -> spaceBeforePt = pts.coerceIn(0f, 48f)
                                inSpcAft -> spaceAfterPt = pts.coerceIn(0f, 48f)
                                inLnSpc && pts > 0f -> {
                                    val basePt = (pDefSizePt ?: levelStyles[indentLevel]?.fontSizePt ?: defaultFontPt).coerceAtLeast(8f)
                                    lineSpacingMultiplier = (pts / basePt).coerceIn(0.85f, 2.2f)
                                }
                            }
                        }
                        inPPr && tag == "spcPct" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toFloatOrNull() ?: 115_000f) / 100_000f
                            if (inLnSpc) lineSpacingMultiplier = pct.coerceIn(0.85f, 2.2f)
                        }
                        inPPr && tag == "defRPr" -> {
                            inPDefRPr = true
                            parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let {
                                pDefSizePt = (it / 100f).coerceIn(7f, 72f)
                            }
                        }
                        inPDefRPr && tag == "solidFill" -> inSolidFill = true
                        inPDefRPr && inSolidFill && (tag == "srgbClr" || tag == "schemeClr") -> {
                            resolveColorFromTag(parser, theme)?.let { pDefColor = it }
                        }
                        tag == "buChar" -> {
                            bullet = parser.getAttributeValue(null, "char") ?: "•"
                            autoNumType = null
                        }
                        tag == "buAutoNum" -> {
                            val type = parser.getAttributeValue(null, "type") ?: "arabicPeriod"
                            val startAt = parser.getAttributeValue(null, "startAt")?.toIntOrNull()
                            val idx = if (previousAutoNumType == type) autoNumIndex else (startAt ?: 1)
                            autoNumType = type
                            bullet = formatAutoBullet(type, idx)
                        }
                        tag == "buNone" -> {
                            bullet = null
                            autoNumType = null
                        }
                        tag == "r" || tag == "fld" -> {
                            val lvlStyle = levelStyles[indentLevel]
                            inRun = true
                            runText = StringBuilder()
                            runBold = false
                            runItalic = false
                            runUnderline = false
                            runStrike = false
                            runFontFamily = null
                            runSizePt = pDefSizePt ?: lvlStyle?.fontSizePt ?: defaultFontPt
                            runColor = pDefColor
                                ?: lvlStyle?.colorArgb
                                ?: fallbackFontColor
                                ?: theme.resolve("tx1")
                                ?: AndroidColor.parseColor("#111827")
                        }
                        tag == "rPr" && inRun -> {
                            inRPr = true
                            val b = parser.getAttributeValue(null, "b")
                            runBold = b == "1" || b == "true"
                            val it = parser.getAttributeValue(null, "i")
                            runItalic = it == "1" || it == "true"
                            val u = parser.getAttributeValue(null, "u")
                            runUnderline = u != null && u != "none"
                            val st = parser.getAttributeValue(null, "strike")
                            runStrike = st != null && st != "noStrike"
                            parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let {
                                runSizePt = (it / 100f).coerceIn(7f, 72f)
                            }
                        }
                        (tag == "latin" || tag == "cs" || tag == "ea") && inRPr -> {
                            val tf = parser.getAttributeValue(null, "typeface")
                            if (!tf.isNullOrBlank() && !tf.startsWith("+")) {
                                runFontFamily = tf
                            }
                        }
                        tag == "solidFill" && inRPr -> inSolidFill = true
                        (tag == "srgbClr" || tag == "schemeClr") && inRPr && inSolidFill -> {
                            resolveColorFromTag(parser, theme)?.let { runColor = it }
                        }
                        tag == "t" && inRun -> inText = true
                        tag == "br" -> runs.add(PptxTextRun("\n", fontSizeSp = runSizePt, colorArgb = runColor))
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) runText.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "t" -> inText = false
                        "solidFill" -> inSolidFill = false
                        "defRPr" -> { inPDefRPr = false; inSolidFill = false }
                        "rPr" -> { inRPr = false; inSolidFill = false }
                        "spcBef" -> inSpcBef = false
                        "spcAft" -> inSpcAft = false
                        "lnSpc" -> inLnSpc = false
                        "pPr" -> inPPr = false
                        "r", "fld" -> {
                            if (runText.isNotEmpty()) {
                                val str = runText.toString()
                                val hasArabic = str.any { it in '\u0600'..'\u06FF' }
                                if (explicitRtl == null && hasArabic) {
                                    explicitRtl = true
                                }
                                runs.add(
                                    PptxTextRun(
                                        text = str,
                                        bold = runBold,
                                        italic = runItalic,
                                        underline = runUnderline,
                                        strike = runStrike,
                                        fontSizeSp = runSizePt,
                                        colorArgb = runColor,
                                        fontFamily = runFontFamily
                                    )
                                )
                            }
                            inRun = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (runs.isEmpty()) return ParsedParagraphResult(null, null)
        val lvlStyle = levelStyles[indentLevel]
        val finalAlign = explicitAlign ?: lvlStyle?.align ?: OfficeTextAlign.START
        val finalRtl = explicitRtl ?: lvlStyle?.isRtl ?: false
        return ParsedParagraphResult(
            paragraph = PptxParagraph(
                runs = runs,
                align = finalAlign,
                isRtl = finalRtl,
                bullet = bullet,
                indentLevel = indentLevel,
                spaceBeforePt = spaceBeforePt,
                spaceAfterPt = spaceAfterPt,
                lineSpacingMultiplier = lineSpacingMultiplier,
                marginLeftPt = marginLeftPt,
                hangingIndentPt = hangingIndentPt
            ),
            autoNumType = autoNumType
        )
    }

    private fun resolveColorFromTag(parser: XmlPullParser, theme: PptxThemePalette): Int? {
        val tag = localName(parser.name)
        val value = parser.getAttributeValue(null, "val")
        var base = when (tag) {
            "srgbClr" -> OfficeColorUtil.parseHexColor(value)
            "schemeClr" -> theme.resolve(value)
            else -> null
        } ?: return null

        val startDepth = parser.depth
        var lumMod: Float? = null
        var lumOff: Float? = null
        var tint: Float? = null
        var shade: Float? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val modVal = parser.getAttributeValue(null, "val")?.toFloatOrNull()?.div(100_000f)
                when (localName(parser.name)) {
                    "lumMod" -> lumMod = modVal
                    "lumOff" -> lumOff = modVal
                    "tint" -> tint = modVal
                    "shade" -> shade = modVal
                }
            }
            event = parser.next()
        }
        if (lumMod != null || lumOff != null || tint != null || shade != null) {
            base = OfficeColorUtil.applyTintOrShade(base, lumMod, lumOff, tint, shade)
        }
        return base
    }

    private fun parseNotesText(xml: String?): String {
        if (xml.isNullOrBlank()) return ""
        val lines = mutableListOf<String>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var insideT = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> if (localName(parser.name) == "t") insideT = true
                    XmlPullParser.TEXT -> if (insideT) buf.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> {
                        val tag = localName(parser.name)
                        if (tag == "t") insideT = false
                        else if (tag == "p") {
                            val line = buf.toString().trim()
                            if (line.isNotEmpty() && !line.all { it.isDigit() }) lines.add(line)
                            buf.setLength(0)
                        }
                    }
                }
                event = parser.next()
            }
        }
        return lines.joinToString("\n")
    }

    private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
        val xml = readEntryText(zip, relsPath) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        map[id] = target
                    }
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun decodeZipBitmap(
        zip: ZipFile,
        entryPath: String,
        cache: MutableMap<String, Bitmap>
    ): Bitmap? {
        cache[entryPath]?.takeIf { !it.isRecycled }?.let { return it }
        val entry = zip.getEntry(entryPath) ?: return null
        if (entry.size > MAX_MEDIA_BYTES) return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > MAX_MEDIA_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val budgetArr = parseMediaBudgetUsed.get() ?: LongArray(1)
            val usedBytes = budgetArr[0]
            val targetCap = when {
                usedBytes >= MAX_CUMULATIVE_MEDIA_BYTES -> 960
                usedBytes >= (MAX_CUMULATIVE_MEDIA_BYTES * 2L) / 3L -> 1440
                else -> MAX_IMAGE_DIM_PX
            }
            var sample = 1
            while (bounds.outWidth / sample > targetCap || bounds.outHeight / sample > targetCap) {
                sample *= 2
            }
            if (targetCap < MAX_IMAGE_DIM_PX && (bounds.outWidth > targetCap || bounds.outHeight > targetCap)) {
                parseDownscaledMedia.get()?.set(0, true)
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            } catch (_: OutOfMemoryError) {
                parseDownscaledMedia.get()?.set(0, true)
                opts.inSampleSize = (sample * 2).coerceAtLeast(2)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
            if (bmp != null) {
                val estBytes = runCatching { bmp.allocationByteCount.toLong() }
                    .getOrDefault(0L)
                    .takeIf { it > 0L }
                    ?: (bmp.width.toLong() * bmp.height.toLong() * 4L)
                budgetArr[0] = usedBytes + estBytes
                cache[entryPath] = bmp
            }
            bmp
        }.getOrNull()
    }

    private fun normalizeZipPath(baseDir: String, target: String): String {
        val cleanTarget = target.replace('\\', '/')
        if (cleanTarget.startsWith("/")) return cleanTarget.removePrefix("/")
        val parts = (baseDir.split('/') + cleanTarget.split('/')).filter { it.isNotEmpty() }
        val resolved = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeLast()
                else -> resolved.addLast(part)
            }
        }
        return resolved.joinToString("/")
    }

    private const val MAX_XML_ENTRY_BYTES = 12 * 1024 * 1024

    private fun readEntryText(zip: ZipFile, path: String): String? {
        val cleanPath = path.trimStart('/')
        val entry = zip.getEntry(cleanPath)
            ?: zip.getEntry(path)
            ?: zip.entries().asSequence().firstOrNull {
                it.name.trimStart('/').equals(cleanPath, ignoreCase = true)
            }
            ?: return null
        return runCatching {
            zip.getInputStream(entry).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_XML_ENTRY_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()
    }

    private fun getEmbedAttr(parser: XmlPullParser): String? {
        for (i in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(i)) == "embed") {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }

    private fun localName(raw: String): String = raw.substringAfter(':')
}
