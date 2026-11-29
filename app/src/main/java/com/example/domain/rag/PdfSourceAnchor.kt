package com.example.domain.rag

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Normalized bounding box in [0.0 .. 1.0] relative to original PDF page dimensions.
 * Coordinates remain valid regardless of zoom level, screen density, device orientation,
 * or split-screen panel width.
 */
data class NormalizedPdfRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = (x + width).coerceIn(0f, 1f)
    val bottom: Float get() = (y + height).coerceIn(0f, 1f)
    val centerX: Float get() = (x + width * 0.5f).coerceIn(0f, 1f)
    val centerY: Float get() = (y + height * 0.5f).coerceIn(0f, 1f)

    fun contains(px: Float, py: Float): Boolean =
        px in x..right && py in y..bottom

    fun isValid(): Boolean =
        x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite() &&
            x in 0f..0.98f && y in 0f..0.98f &&
            width in 0.01f..1.0f && height in 0.005f..1.0f

    fun clamped(): NormalizedPdfRect {
        val cx = x.coerceIn(0f, 0.96f)
        val cy = y.coerceIn(0f, 0.96f)
        val cw = width.coerceIn(0.02f, (1f - cx).coerceAtLeast(0.02f))
        val ch = height.coerceIn(0.012f, (1f - cy).coerceAtLeast(0.012f))
        return NormalizedPdfRect(cx, cy, cw, ch)
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("w", width.toDouble())
        put("h", height.toDouble())
    }

    fun toCompactCsv(): String =
        "%.4f,%.4f,%.4f,%.4f".format(java.util.Locale.US, x, y, width, height)

    companion object {
        fun fromJsonObject(obj: JSONObject?): NormalizedPdfRect? {
            if (obj == null) return null
            val x = obj.optDouble("x", Double.NaN).toFloat()
            val y = obj.optDouble("y", Double.NaN).toFloat()
            val w = obj.optDouble("w", obj.optDouble("width", Double.NaN)).toFloat()
            val h = obj.optDouble("h", obj.optDouble("height", Double.NaN)).toFloat()
            if (x.isNaN() || y.isNaN() || w.isNaN() || h.isNaN()) return null
            val candidate = NormalizedPdfRect(x, y, w, h)
            return if (candidate.isValid()) candidate.clamped() else null
        }

        fun fromCompactCsv(csv: String): NormalizedPdfRect? {
            val parts = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
            if (parts.size != 4) return null
            val candidate = NormalizedPdfRect(parts[0], parts[1], parts[2], parts[3])
            return if (candidate.isValid()) candidate.clamped() else null
        }

        fun unionAll(boxes: List<NormalizedPdfRect>): NormalizedPdfRect? {
            val valid = boxes.filter { it.isValid() }
            if (valid.isEmpty()) return null
            val minX = valid.minOf { it.x }.coerceIn(0f, 0.98f)
            val minY = valid.minOf { it.y }.coerceIn(0f, 0.98f)
            val maxR = valid.maxOf { it.right }.coerceIn(minX + 0.02f, 1f)
            val maxB = valid.maxOf { it.bottom }.coerceIn(minY + 0.012f, 1f)
            return NormalizedPdfRect(
                x = minX,
                y = minY,
                width = (maxR - minX).coerceIn(0.02f, 1f),
                height = (maxB - minY).coerceIn(0.012f, 1f)
            )
        }
    }
}

enum class SourceAnchorType(val arBadge: String, val enBadge: String) {
    EXACT_BBOX("إحداثيات دقيقة", "Exact Coordinates"),
    QUOTE_RESOLVED("مطابقة نصية دقيقة", "Exact Quote Match"),
    OCR_LINE_RESOLVED("مطابقة بصرية OCR", "OCR Line Match"),
    PAGE_APPROXIMATE("موقع تقريبي بالصفحة", "Approximate Page Location");

    val isPreciseRegion: Boolean
        get() = this != PAGE_APPROXIMATE

    companion object {
        fun fromRaw(raw: String): SourceAnchorType =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                ?: PAGE_APPROXIMATE
    }
}

/**
 * Structured precision source anchor model associating an AI claim, definition, or explanation
 * with its exact document ID, page number, verbatim quote, and normalized bounding box(es).
 */
data class PdfSourceAnchor(
    val anchorId: String = "anc_${UUID.randomUUID().toString().replace("-", "").take(10)}",
    val documentId: String = "",
    val documentName: String,
    val pageNumber: Int, // 1-based
    val extractedText: String = "",
    val exactQuote: String = "",
    val normalizedBoundingBox: NormalizedPdfRect? = null,
    val boundingBoxes: List<NormalizedPdfRect> = emptyList(),
    val anchorType: SourceAnchorType = SourceAnchorType.PAGE_APPROXIMATE,
    val sourceConfidence: Float = 0.85f,
    val documentFingerprint: String = "",
    val chunkId: String = ""
) {
    val effectiveBoundingBoxes: List<NormalizedPdfRect>
        get() = when {
            boundingBoxes.isNotEmpty() -> boundingBoxes.map { it.clamped() }
            normalizedBoundingBox != null && normalizedBoundingBox.isValid() -> listOf(normalizedBoundingBox.clamped())
            else -> emptyList()
        }

    val primaryBoundingBox: NormalizedPdfRect?
        get() = normalizedBoundingBox?.takeIf { it.isValid() }?.clamped()
            ?: NormalizedPdfRect.unionAll(boundingBoxes)

    val hasExactRegion: Boolean
        get() = anchorType.isPreciseRegion && primaryBoundingBox != null

    val isApproximatePageOnly: Boolean
        get() = !hasExactRegion

    fun toPdfCitation(): PdfCitation = PdfCitation(
        fileName = documentName,
        pageNumber = pageNumber.coerceAtLeast(1)
    )

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", anchorId)
        put("docId", documentId)
        put("file", documentName)
        put("page", pageNumber.coerceAtLeast(1))
        if (extractedText.isNotBlank()) put("text", extractedText.take(320))
        if (exactQuote.isNotBlank()) put("quote", exactQuote.take(280))
        if (documentFingerprint.isNotBlank()) put("docFp", documentFingerprint.take(64))
        if (chunkId.isNotBlank()) put("chunkId", chunkId.take(96))
        primaryBoundingBox?.let { put("bbox", it.toJsonObject()) }
        if (boundingBoxes.isNotEmpty()) {
            put("bboxes", JSONArray().apply {
                boundingBoxes.take(6).forEach { put(it.toJsonObject()) }
            })
        }
        put("type", anchorType.name)
        put("conf", sourceConfidence.toDouble())
    }

    /**
     * Serializes to a compact string for persistence in Room / Firestore `citations` lists
     * while remaining 100% compatible with legacy `fileName|pageNumber` readers.
     */
    fun toStorageString(): String {
        if (documentId.isBlank() && exactQuote.isBlank() && primaryBoundingBox == null && documentFingerprint.isBlank() && chunkId.isBlank()) {
            return "${documentName}|${pageNumber.coerceAtLeast(1)}"
        }
        return runCatching { toJsonObject().toString() }.getOrElse {
            fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            val bboxPart = primaryBoundingBox?.let {
                ",\"bbox\":{\"x\":${it.x},\"y\":${it.y},\"w\":${it.width},\"h\":${it.height}}"
            }.orEmpty()
            val fpPart = if (documentFingerprint.isNotBlank()) ",\"docFp\":\"${esc(documentFingerprint.take(64))}\"" else ""
            val chunkPart = if (chunkId.isNotBlank()) ",\"chunkId\":\"${esc(chunkId.take(96))}\"" else ""
            "{\"id\":\"${esc(anchorId)}\",\"docId\":\"${esc(documentId)}\",\"file\":\"${esc(documentName)}\",\"page\":${pageNumber.coerceAtLeast(1)},\"text\":\"${esc(extractedText.take(320))}\",\"quote\":\"${esc(exactQuote.take(280))}\",\"type\":\"${anchorType.name}\",\"conf\":$sourceConfidence$fpPart$chunkPart$bboxPart}"
        }
    }

    companion object {
        fun fromPdfCitation(
            citation: PdfCitation,
            documentId: String = "",
            exactQuote: String = ""
        ): PdfSourceAnchor = PdfSourceAnchor(
            documentId = documentId,
            documentName = citation.fileName,
            pageNumber = citation.pageNumber.coerceAtLeast(1),
            exactQuote = exactQuote,
            anchorType = SourceAnchorType.PAGE_APPROXIMATE,
            sourceConfidence = 0.75f
        )

        fun fromJsonObject(obj: JSONObject): PdfSourceAnchor? {
            val file = obj.optString("file", obj.optString("fileName", obj.optString("documentName"))).trim()
            val docId = obj.optString("docId", obj.optString("documentId")).trim()
            val page = obj.optInt("page", obj.optInt("pageNumber", 1)).coerceAtLeast(1)
            if (file.isEmpty() && docId.isEmpty()) return null

            val bboxesArr = obj.optJSONArray("bboxes") ?: obj.optJSONArray("boundingBoxes")
            val parsedBoxes = mutableListOf<NormalizedPdfRect>()
            if (bboxesArr != null) {
                for (i in 0 until bboxesArr.length()) {
                    NormalizedPdfRect.fromJsonObject(bboxesArr.optJSONObject(i))?.let { parsedBoxes.add(it) }
                }
            }
            val singleBox = NormalizedPdfRect.fromJsonObject(
                obj.optJSONObject("bbox") ?: obj.optJSONObject("normalizedBoundingBox")
            ) ?: NormalizedPdfRect.unionAll(parsedBoxes)
            if (parsedBoxes.isEmpty() && singleBox != null) {
                parsedBoxes.add(singleBox)
            }

            val quote = obj.optString("quote", obj.optString("exactQuote")).trim()
            val rawType = obj.optString("type", obj.optString("anchorType"))
            val resolvedType = when {
                rawType.isNotBlank() -> SourceAnchorType.fromRaw(rawType)
                singleBox != null -> SourceAnchorType.EXACT_BBOX
                else -> SourceAnchorType.PAGE_APPROXIMATE
            }

            return PdfSourceAnchor(
                anchorId = obj.optString("id", "anc_${UUID.randomUUID().toString().replace("-", "").take(8)}"),
                documentId = docId,
                documentName = file.ifBlank { docId },
                pageNumber = page,
                extractedText = obj.optString("text", obj.optString("extractedText")).trim(),
                exactQuote = quote,
                normalizedBoundingBox = singleBox,
                boundingBoxes = parsedBoxes,
                anchorType = if (singleBox == null && resolvedType.isPreciseRegion) {
                    SourceAnchorType.PAGE_APPROXIMATE
                } else {
                    resolvedType
                },
                sourceConfidence = obj.optDouble("conf", obj.optDouble("sourceConfidence", 0.85))
                    .toFloat().coerceIn(0.1f, 1.0f),
                documentFingerprint = obj.optString("docFp", obj.optString("documentFingerprint")).trim(),
                chunkId = obj.optString("chunkId").trim()
            )
        }

        /**
         * Backward-compatible parser supporting both JSON-encoded `PdfSourceAnchor` strings
         * and legacy `"fileName|pageNumber"` strings.
         */
        fun fromStorageString(raw: String): PdfSourceAnchor? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val viaOrgJson = runCatching {
                    fromJsonObject(JSONObject(trimmed))
                }.getOrNull()
                if (viaOrgJson != null) return viaOrgJson
                return parseJsonWithoutOrgJson(trimmed)
            }
            val legacy = PdfCitation.fromStorageString(trimmed) ?: return null
            return fromPdfCitation(legacy)
        }

        private fun parseJsonWithoutOrgJson(json: String): PdfSourceAnchor? = runCatching {
            fun strField(key: String): String =
                Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.getOrNull(1)?.trim().orEmpty()

            val file = strField("file").ifBlank { strField("fileName") }.ifBlank { strField("documentName") }
            val docId = strField("docId").ifBlank { strField("documentId") }
            if (file.isEmpty() && docId.isEmpty()) return null

            val page = Regex("\"(?:page|pageNumber)\"\\s*:\\s*(\\d+)").find(json)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val quote = strField("quote").ifBlank { strField("exactQuote") }
            val text = strField("text").ifBlank { strField("extractedText") }
            val rawType = strField("type").ifBlank { strField("anchorType") }
            val docFp = strField("docFp").ifBlank { strField("documentFingerprint") }
            val chunkId = strField("chunkId")
            val conf = Regex("\"(?:conf|sourceConfidence)\"\\s*:\\s*([0-9.]+)").find(json)
                ?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceIn(0.1f, 1f) ?: 0.85f

            val bboxMatch = Regex("\"bbox\"\\s*:\\s*\\{\\s*\"x\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"y\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"w(?:idth)?\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"h(?:eight)?\"\\s*:\\s*([0-9.]+)").find(json)
            val bbox = bboxMatch?.let { m ->
                val x = m.groupValues[1].toFloatOrNull() ?: return@let null
                val y = m.groupValues[2].toFloatOrNull() ?: return@let null
                val w = m.groupValues[3].toFloatOrNull() ?: return@let null
                val h = m.groupValues[4].toFloatOrNull() ?: return@let null
                NormalizedPdfRect(x, y, w, h).takeIf { it.isValid() }?.clamped()
            }
            val resolvedType = when {
                rawType.isNotBlank() -> SourceAnchorType.fromRaw(rawType)
                bbox != null -> SourceAnchorType.EXACT_BBOX
                else -> SourceAnchorType.PAGE_APPROXIMATE
            }
            PdfSourceAnchor(
                anchorId = strField("id").ifBlank { "anc_fallback" },
                documentId = docId,
                documentName = file.ifBlank { docId },
                pageNumber = page,
                extractedText = text,
                exactQuote = quote,
                normalizedBoundingBox = bbox,
                boundingBoxes = listOfNotNull(bbox),
                anchorType = resolvedType,
                sourceConfidence = conf,
                documentFingerprint = docFp,
                chunkId = chunkId
            )
        }.getOrNull()
    }
}
