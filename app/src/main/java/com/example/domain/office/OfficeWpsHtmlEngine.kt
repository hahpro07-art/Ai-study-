package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.util.Base64
import com.example.domain.ecosystem.DocxPaperTheme
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin offline HTML5 + CSS3 + SVG document engine generating
 * WPS-Office-grade paginated pages (DOCX), vector slides (PPTX), and
 * sticky-pane interactive spreadsheets (XLSX) for Chromium WebView.
 */
object OfficeWpsHtmlEngine {

    fun buildDocxHtml(
        document: DocxDocument,
        paperTheme: DocxPaperTheme,
        isSystemDark: Boolean,
        isAr: Boolean,
        fontScale: Float = 1f
    ): String {
        val effectiveDark = paperTheme == DocxPaperTheme.DARK ||
            (paperTheme == DocxPaperTheme.AUTO && isSystemDark)
        val deskBg = when {
            effectiveDark -> "#11151C"
            paperTheme == DocxPaperTheme.SEPIA -> "#E9DFCC"
            else -> "#E5E7EB"
        }
        val pageBg = when {
            paperTheme == DocxPaperTheme.LIGHT -> "#FFFFFF"
            paperTheme == DocxPaperTheme.SEPIA -> "#FBF6EC"
            paperTheme == DocxPaperTheme.DARK -> "#1A2029"
            isSystemDark -> "#1A2029"
            else -> "#FFFFFF"
        }
        val pageBorder = when {
            paperTheme == DocxPaperTheme.SEPIA -> "#D8CBB2"
            effectiveDark -> "#2D3644"
            else -> "#CBD5E1"
        }
        val bodyInk = if (effectiveDark) "#E5EAF2" else "#1E293B"
        val headingInk = if (effectiveDark) "#F8FAFC" else "#0F172A"
        val mutedInk = if (effectiveDark) "#94A3B8" else "#64748B"
        val linkInk = if (effectiveDark) "#60A5FA" else "#2563EB"
        val tblBorder = if (effectiveDark) "#334155" else "#CBD5E1"
        val tblHeaderBg = if (effectiveDark) "#222B38" else "#F1F5F9"
        val codeBg = if (effectiveDark) "#252D3B" else "#F1F5F9"

        val pageWidthPx = (document.pageWidthPt * 1.25f).coerceIn(660f, 980f)
        val minPageHeightPx = (document.pageHeightPt * 1.25f).coerceIn(820f, 1320f)
        val padTop = (document.marginTopPt * 1.15f).coerceIn(28f, 96f)
        val padRight = (document.marginRightPt * 1.15f).coerceIn(28f, 96f)
        val padBottom = (document.marginBottomPt * 1.15f).coerceIn(28f, 96f)
        val padLeft = (document.marginLeftPt * 1.15f).coerceIn(28f, 96f)
        val scalePct = (fontScale.coerceIn(0.75f, 2.0f) * 100f).roundToInt()

        val pagesHtml = buildDocxPagesHtml(
            document = document,
            effectiveDark = effectiveDark,
            bodyInk = bodyInk,
            headingInk = headingInk,
            mutedInk = mutedInk,
            linkInk = linkInk,
            isAr = isAr
        )

        return """
<!DOCTYPE html>
<html lang="${if (isAr) "ar" else "en"}">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=4.0, user-scalable=yes"/>
<style>
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body {
    margin: 0; padding: 0;
    background: $deskBg;
    color: $bodyInk;
    font-family: 'Noto Sans Arabic', 'Noto Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
    font-size: ${scalePct}%;
    line-height: 1.55;
    overflow-anchor: none;
    overscroll-behavior: none;
    touch-action: pan-x pan-y pinch-zoom;
  }
  .wps-desk {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 14px;
    padding: 6px 4px 42px;
    min-width: 100%;
  }
  .wps-page {
    width: min(${pageWidthPx.roundToInt()}px, calc(100% - 4px));
    min-width: min(300px, 100%);
    min-height: ${minPageHeightPx.roundToInt()}px;
    background: $pageBg;
    border: 1px solid $pageBorder;
    border-radius: 6px;
    box-shadow: 0 3px 14px rgba(15, 23, 42, 0.12);
    padding: ${padTop.roundToInt()}px ${padRight.roundToInt()}px ${padBottom.roundToInt()}px ${padLeft.roundToInt()}px;
    display: flex;
    flex-direction: column;
    position: relative;
  }
  @media (min-width: 700px) {
    .wps-page {
      width: ${pageWidthPx.roundToInt()}px;
    }
  }
  .wps-hdr {
    font-size: 0.72rem;
    color: $mutedInk;
    border-bottom: 1px solid $tblBorder;
    padding-bottom: 6px;
    margin-bottom: 14px;
  }
  .wps-ftr {
    margin-top: auto;
    padding-top: 12px;
    border-top: 1px solid $tblBorder;
    display: flex;
    justify-content: space-between;
    font-size: 0.72rem;
    color: $mutedInk;
  }
  .wps-body { flex: 1; }
  p { margin: 0 0 8px 0; word-wrap: break-word; overflow-wrap: anywhere; }
  h1, h2, h3, h4, h5 { color: $headingInk; margin: 14px 0 6px 0; line-height: 1.3; }
  h1 { font-size: 1.55em; font-weight: 700; }
  h2 { font-size: 1.32em; font-weight: 700; }
  h3 { font-size: 1.16em; font-weight: 600; }
  h4 { font-size: 1.05em; font-weight: 600; }
  a { color: $linkInk; text-decoration: underline; }
  code.wps-mono {
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    background: $codeBg;
    padding: 1px 4px;
    border-radius: 4px;
    font-size: 0.9em;
  }
  .wps-img-wrap {
    margin: 10px 0;
    text-align: center;
  }
  .wps-img-wrap img {
    max-width: 100%;
    height: auto;
    border-radius: 6px;
    box-shadow: 0 1px 4px rgba(0,0,0,0.08);
  }
  .wps-tbl-wrap {
    width: 100%;
    overflow-x: auto;
    margin: 10px 0;
  }
  table.wps-tbl {
    width: 100%;
    border-collapse: collapse;
    table-layout: fixed;
    font-size: 0.9em;
  }
  table.wps-tbl td, table.wps-tbl th {
    border: 1px solid $tblBorder;
    padding: 6px 8px;
    vertical-align: top;
    word-wrap: break-word;
    overflow-wrap: anywhere;
  }
  table.wps-tbl th {
    background: $tblHeaderBg;
    font-weight: 600;
    color: $headingInk;
  }
  .wps-page-badge {
    display: inline-block;
    background: $tblHeaderBg;
    color: $mutedInk;
    padding: 2px 8px;
    border-radius: 999px;
    font-weight: 600;
  }
  mark.wps-hit {
    background: #FDE047;
    color: #0F172A;
    border-radius: 2px;
    padding: 0 1px;
  }
  mark.wps-hit.active {
    background: #FB923C;
    outline: 2px solid #EA580C;
  }
</style>
</head>
<body>
<div class="wps-desk">
$pagesHtml
</div>
<script>
${sharedSearchAndBridgeJs()}
function wpsScrollToBlock(blockIdx) {
  var el = document.querySelector('[data-block-index="' + blockIdx + '"]');
  if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
}
</script>
</body>
</html>
""".trimIndent()
    }

    private fun buildDocxPagesHtml(
        document: DocxDocument,
        effectiveDark: Boolean,
        bodyInk: String,
        headingInk: String,
        mutedInk: String,
        linkInk: String,
        isAr: Boolean
    ): String {
        val sb = StringBuilder()
        val pageChunks = mutableListOf<Pair<Int, List<Pair<Int, DocxBlock>>>>()
        var currentPageNum = 1
        var currentBlocks = mutableListOf<Pair<Int, DocxBlock>>()

        document.blocks.forEachIndexed { idx, block ->
            if (block is DocxBlock.PageBreak) {
                pageChunks.add(currentPageNum to currentBlocks)
                currentPageNum = block.pageIndexAfter
                currentBlocks = mutableListOf()
            } else {
                currentBlocks.add(idx to block)
            }
        }
        if (currentBlocks.isNotEmpty() || pageChunks.isEmpty()) {
            pageChunks.add(currentPageNum to currentBlocks)
        }

        val totalPages = pageChunks.size.coerceAtLeast(1)
        val headerText = document.headers.joinToString("  •  ").take(140)
        val footerText = document.footers.joinToString("  •  ").take(140)

        val imageCount = document.blocks.count { it is DocxBlock.Image } +
            document.blocks.filterIsInstance<DocxBlock.Table>().sumOf { tbl ->
                tbl.rows.sumOf { row -> row.sumOf { it.images.size } }
            }
        val (imgMaxDim, imgQuality) = adaptiveImageBudget(imageCount, defaultMaxDim = 1400)
        val (cellImgMaxDim, _) = adaptiveImageBudget(imageCount, defaultMaxDim = 820)

        pageChunks.forEachIndexed { pagePos, (pageNum, blocks) ->
            sb.append("""<section class="wps-page" id="wps-page-$pageNum">""")
            if (headerText.isNotBlank()) {
                sb.append("""<div class="wps-hdr">${escapeHtml(headerText)}</div>""")
            }
            sb.append("""<div class="wps-body">""")
            for ((blockIdx, block) in blocks) {
                when (block) {
                    is DocxBlock.Paragraph -> sb.append(
                        renderDocxParagraphHtml(blockIdx, block, effectiveDark, bodyInk, headingInk, linkInk)
                    )
                    is DocxBlock.Image -> {
                        val uri = bitmapToDataUri(block.bitmap, maxDim = imgMaxDim, jpegQuality = imgQuality)
                        if (uri != null) {
                            sb.append("""<div class="wps-img-wrap" data-block-index="$blockIdx"><img src="$uri" alt="Document image"/></div>""")
                        }
                    }
                    is DocxBlock.Table -> sb.append(
                        renderDocxTableHtml(blockIdx, block, effectiveDark, bodyInk, headingInk, linkInk, cellImgMaxDim, imgQuality)
                    )
                    is DocxBlock.PageBreak -> Unit
                }
            }
            sb.append("</div>")
            sb.append("""<div class="wps-ftr">""")
            sb.append("""<span>${escapeHtml(footerText)}</span>""")
            val pageLabel = if (isAr) "صفحة $pageNum / $totalPages" else "${com.example.core.uiLabel("Page")} $pageNum / $totalPages"
            sb.append("""<span class="wps-page-badge">$pageLabel</span>""")
            sb.append("""</div></section>""")
        }
        return sb.toString()
    }

    private fun renderDocxParagraphHtml(
        blockIdx: Int,
        para: DocxBlock.Paragraph,
        effectiveDark: Boolean,
        defaultInk: String,
        headingInk: String,
        linkInk: String
    ): String {
        val tag = when (para.headingLevel) {
            1 -> "h1"
            2 -> "h2"
            3 -> "h3"
            4 -> "h4"
            else -> "p"
        }
        val textAlign = when {
            para.align == OfficeTextAlign.CENTER -> "center"
            para.align == OfficeTextAlign.END -> if (para.isRtl) "left" else "right"
            para.align == OfficeTextAlign.JUSTIFY -> "justify"
            else -> if (para.isRtl) "right" else "left"
        }
        val dir = if (para.isRtl) "rtl" else "ltr"
        val style = StringBuilder()
        style.append("text-align:$textAlign;")
        if (para.spaceBeforeDp > 0f) style.append("margin-top:${para.spaceBeforeDp.roundToInt()}px;")
        if (para.spaceAfterDp > 0f) style.append("margin-bottom:${para.spaceAfterDp.roundToInt()}px;")
        style.append("line-height:${String.format(Locale.US, "%.2f", para.lineSpacingMultiplier.coerceIn(1.1f, 2.4f))};")

        val totalIndent = (para.indentLevel * 18f) + para.leftIndentDp
        if (totalIndent > 0f) {
            val side = if (para.isRtl) "padding-right" else "padding-left"
            style.append("$side:${totalIndent.roundToInt()}px;")
        }
        if (para.shadingColorArgb != null && !effectiveDark) {
            style.append("background:${toCssHex(para.shadingColorArgb)};padding:6px 10px;border-radius:6px;")
        }
        if (para.hasLeftBorder) {
            val borderHex = para.leftBorderColorArgb?.let { toCssHex(it) } ?: linkInk
            val side = if (para.isRtl) "border-right" else "border-left"
            val padSide = if (para.isRtl) "padding-right" else "padding-left"
            style.append("$side:3px solid $borderHex;$padSide:10px;")
        }

        val sb = StringBuilder()
        sb.append("""<$tag data-block-index="$blockIdx" dir="$dir" style="$style">""")
        if (!para.bulletPrefix.isNullOrBlank()) {
            sb.append("""<span style="font-weight:700;color:$headingInk;margin-inline-end:6px;">${escapeHtml(para.bulletPrefix)}</span>""")
        }
        for (run in para.runs) {
            sb.append(renderDocxRunHtml(run, effectiveDark, defaultInk, linkInk))
        }
        sb.append("</$tag>")
        return sb.toString()
    }

    private fun renderDocxRunHtml(
        run: DocxRun,
        effectiveDark: Boolean,
        defaultInk: String,
        linkInk: String
    ): String {
        val textHtml = escapeHtml(run.text).replace("\n", "<br/>")
        val style = StringBuilder()
        if (run.bold) style.append("font-weight:700;")
        if (run.italic) style.append("font-style:italic;")
        if (run.underline && run.strike) style.append("text-decoration:underline line-through;")
        else if (run.underline) style.append("text-decoration:underline;")
        else if (run.strike) style.append("text-decoration:line-through;")
        if (run.fontSizeSp != null) {
            val pt = run.fontSizeSp.coerceIn(9f, 38f)
            style.append("font-size:${String.format(Locale.US, "%.1f", pt)}pt;")
        }
        val colorHex = when {
            !run.hyperlinkUrl.isNullOrBlank() -> linkInk
            run.colorArgb != null -> contrastSafeCssHex(run.colorArgb, effectiveDark, defaultInk)
            else -> null
        }
        if (colorHex != null) style.append("color:$colorHex;")
        if (run.highlightArgb != null) {
            style.append("background:${toCssHex(run.highlightArgb)};color:#0F172A;border-radius:2px;padding:0 2px;")
        }

        var wrapped = if (run.isMonospace) {
            """<code class="wps-mono" style="$style">$textHtml</code>"""
        } else if (style.isNotEmpty()) {
            """<span style="$style">$textHtml</span>"""
        } else {
            textHtml
        }
        if (run.isSuperscript) wrapped = "<sup>$wrapped</sup>"
        else if (run.isSubscript) wrapped = "<sub>$wrapped</sub>"

        val url = sanitizeHref(run.hyperlinkUrl)
        return if (url != null) {
            """<a href="${escapeHtmlAttr(url)}">$wrapped</a>"""
        } else {
            wrapped
        }
    }

    private fun renderDocxTableHtml(
        blockIdx: Int,
        table: DocxBlock.Table,
        effectiveDark: Boolean,
        bodyInk: String,
        headingInk: String,
        linkInk: String,
        cellImgMaxDim: Int = 900,
        imgQuality: Int = 85
    ): String {
        val rowCount = table.rows.size
        // Pre-compute rowspans for vMerge
        val rowSpans = Array(rowCount) { r -> IntArray(table.rows[r].size) { 1 } }
        for (r in 0 until rowCount) {
            val row = table.rows[r]
            for (c in row.indices) {
                val cell = row[c]
                if (!cell.isVerticalMergedContinuation) {
                    var span = 1
                    var rr = r + 1
                    while (rr < rowCount) {
                        val below = table.rows[rr].getOrNull(c)
                        if (below != null && below.isVerticalMergedContinuation) {
                            span++
                            rr++
                        } else break
                    }
                    rowSpans[r][c] = span
                }
            }
        }

        val sb = StringBuilder()
        sb.append("""<div class="wps-tbl-wrap" data-block-index="$blockIdx"><table class="wps-tbl">""")
        if (table.columnWeights.isNotEmpty()) {
            sb.append("<colgroup>")
            val sum = table.columnWeights.sum().takeIf { it > 0f } ?: 1f
            table.columnWeights.forEach { w ->
                val pct = ((w / sum) * 100f).coerceIn(5f, 95f)
                sb.append("""<col style="width:${String.format(Locale.US, "%.1f", pct)}%"/>""")
            }
            sb.append("</colgroup>")
        }
        for (r in 0 until rowCount) {
            val row = table.rows[r]
            sb.append("<tr>")
            for (c in row.indices) {
                val cell = row[c]
                if (cell.isVerticalMergedContinuation) continue
                val cellTag = if (cell.isHeader) "th" else "td"
                val spanAttrs = buildString {
                    if (cell.colSpan > 1) append(""" colspan="${cell.colSpan}"""")
                    val rs = rowSpans[r][c]
                    if (rs > 1) append(""" rowspan="$rs"""")
                }
                val bgStyle = if (cell.fillColorArgb != null && !effectiveDark) {
                    """ style="background:${toCssHex(cell.fillColorArgb)};""""
                } else ""
                sb.append("<$cellTag$spanAttrs$bgStyle>")
                for (p in cell.paragraphs) {
                    sb.append(renderDocxParagraphHtml(blockIdx, p, effectiveDark, bodyInk, headingInk, linkInk))
                }
                for (img in cell.images) {
                    val uri = bitmapToDataUri(img.bitmap, maxDim = cellImgMaxDim, jpegQuality = imgQuality)
                    if (uri != null) {
                        sb.append("""<div class="wps-img-wrap"><img src="$uri" alt="Cell image"/></div>""")
                    }
                }
                sb.append("</$cellTag>")
            }
            sb.append("</tr>")
        }
        sb.append("</table></div>")
        return sb.toString()
    }

    // ---------- PowerPoint (PPTX) HTML5 + SVG Engine ----------

    fun buildPptxHtml(
        presentation: PptxPresentation,
        isSystemDark: Boolean,
        isAr: Boolean
    ): String {
        val deskBg = if (isSystemDark) "#11151C" else "#E2E8F0"
        val noteBg = if (isSystemDark) "#1E2532" else "#F8FAFC"
        val noteBorder = if (isSystemDark) "#334155" else "#CBD5E1"
        val noteInk = if (isSystemDark) "#CBD5E1" else "#334155"

        val baseW = 960f
        val baseH = (baseW / presentation.aspectRatio).coerceIn(380f, 1200f)
        val slideWidthPt = (presentation.slideWidthEmu / 12_700f).coerceAtLeast(360f)
        val ptToCanvasPx = baseW / slideWidthPt
        val slidesHtml = StringBuilder()

        val pptxImageCount = presentation.slides.sumOf { slide ->
            (if (slide.background.imageBitmap != null) 1 else 0) +
                slide.elements.count { it is PptxSlideElement.Image }
        }
        val (slideImgMaxDim, slideImgQuality) = adaptiveImageBudget(pptxImageCount, defaultMaxDim = 1400)

        presentation.slides.forEach { slide ->
            val slideTitle = slide.inferredTitle
            val label = buildString {
                append(if (isAr) "شريحة ${slide.slideNumber} / ${presentation.slides.size}" else "${com.example.core.uiLabel("Slide")} ${slide.slideNumber} / ${presentation.slides.size}")
                if (slideTitle.isNotBlank()) append(" • ").append(escapeHtml(slideTitle))
            }
            slidesHtml.append("""<div class="wps-slide-wrap" id="wps-slide-${slide.slideNumber}" data-slide="${slide.slideNumber}">""")
            slidesHtml.append("""<div class="wps-slide-hdr">$label</div>""")

            val bgStyle = buildString {
                val bg = slide.background
                if (bg.gradientEndColor != null) {
                    append("background: linear-gradient(180deg, ${toCssHex(bg.solidColor)}, ${toCssHex(bg.gradientEndColor)});")
                } else {
                    append("background: ${toCssHex(bg.solidColor)};")
                }
            }
            slidesHtml.append("""<div class="wps-slide-frame"><div class="wps-slide-canvas" style="width:${baseW.roundToInt()}px;height:${baseH.roundToInt()}px;$bgStyle">""")
            slide.background.imageBitmap?.let { bmp ->
                bitmapToDataUri(bmp, maxDim = slideImgMaxDim, jpegQuality = slideImgQuality)?.let { uri ->
                    slidesHtml.append("""<img src="$uri" style="position:absolute;inset:0;width:100%;height:100%;object-fit:cover;pointer-events:none;" alt=""/>""")
                }
            }

            slide.elements.forEachIndexed { idx, el ->
                slidesHtml.append(
                    renderPptxElementHtml(
                        el = el,
                        baseW = baseW,
                        baseH = baseH,
                        ptToCanvasPx = ptToCanvasPx,
                        slideNum = slide.slideNumber,
                        elIdx = idx,
                        imgMaxDim = slideImgMaxDim,
                        imgQuality = slideImgQuality,
                        isAr = isAr
                    )
                )
            }
            slidesHtml.append("""</div></div>""")

            if (slide.speakerNotes.isNotBlank()) {
                val notesTitle = if (isAr) "ملاحظات المحاضر" else com.example.core.uiLabel("Speaker Notes")
                slidesHtml.append(
                    """<details class="wps-notes"><summary>$notesTitle</summary><div class="wps-notes-body">${escapeHtml(slide.speakerNotes).replace("\n", "<br/>")}</div></details>"""
                )
            }
            slidesHtml.append("</div>")
        }

        return """
<!DOCTYPE html>
<html lang="${if (isAr) "ar" else "en"}">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=4.0, user-scalable=yes"/>
<style>
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body {
    margin: 0; padding: 0;
    background: $deskBg;
    font-family: 'Noto Sans Arabic', 'Noto Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
    overflow-anchor: none;
    overscroll-behavior: none;
    touch-action: pan-x pan-y pinch-zoom;
  }
  .wps-deck {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 24px;
    padding: 8px 6px 72px;
  }
  .wps-slide-wrap {
    width: 100%;
    max-width: 960px;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .wps-slide-hdr {
    border-inline-start: 3px solid currentColor;
    font-size: 14px;
    font-weight: 600;
    color: $noteInk;
    padding: 0 4px;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .wps-slide-frame {
    width: 100%;
    overflow: hidden;
    border-radius: 8px;
    border: 1px solid $noteBorder;
    box-shadow: 0 4px 16px rgba(15, 23, 42, 0.16);
    background: #FFFFFF;
  }
  .wps-slide-canvas {
    position: relative;
    transform-origin: top left;
    overflow: hidden;
  }
  .wps-notes {
    background: $noteBg;
    border: 1px solid $noteBorder;
    border-radius: 8px;
    padding: 8px 12px;
    color: $noteInk;
    font-size: 13px;
  }
  .wps-notes summary {
    font-weight: 600;
    cursor: pointer;
    user-select: none;
  }
  .wps-notes-body {
    margin-top: 6px;
    line-height: 1.5;
  }
  mark.wps-hit { background: #FDE047; color: #0F172A; border-radius: 2px; }
  mark.wps-hit.active { background: #FB923C; outline: 2px solid #EA580C; }
</style>
</head>
<body>
<div class="wps-deck">
$slidesHtml
</div>
<script>
var __lastSlideDeckWidth = 0;
function scaleSlides(force) {
  var frames = document.querySelectorAll('.wps-slide-frame');
  if (!frames.length) return;
  var probeW = frames[0].clientWidth || (window.innerWidth - 20);
  if (!force && __lastSlideDeckWidth > 0 && Math.abs(probeW - __lastSlideDeckWidth) <= 2) return;
  __lastSlideDeckWidth = probeW;
  frames.forEach(function(frame) {
    var canvas = frame.querySelector('.wps-slide-canvas');
    if (!canvas) return;
    var naturalW = parseFloat(canvas.style.width) || 960;
    var naturalH = parseFloat(canvas.style.height) || 540;
    var availW = frame.clientWidth || probeW;
    var scale = availW / naturalW;
    canvas.style.transform = 'scale(' + scale + ')';
    frame.style.height = Math.round(naturalH * scale) + 'px';
  });
}
window.addEventListener('resize', function() { scaleSlides(false); });
document.addEventListener('DOMContentLoaded', function() { scaleSlides(true); });
scaleSlides(true);
${sharedSearchAndBridgeJs()}
function wpsScrollToSlide(slideNum) {
  var el = document.getElementById('wps-slide-' + slideNum);
  if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
}
</script>
</body>
</html>
""".trimIndent()
    }

    private fun renderPptxElementHtml(
        el: PptxSlideElement,
        baseW: Float,
        baseH: Float,
        ptToCanvasPx: Float = 1f,
        slideNum: Int,
        elIdx: Int,
        imgMaxDim: Int = 1400,
        imgQuality: Int = 85,
        isAr: Boolean = false
    ): String {
        val leftPct = String.format(Locale.US, "%.3f%%", el.bounds.x * 100f)
        val topPct = String.format(Locale.US, "%.3f%%", el.bounds.y * 100f)
        val widthPct = String.format(Locale.US, "%.3f%%", el.bounds.w * 100f)
        val heightPct = String.format(Locale.US, "%.3f%%", el.bounds.h * 100f)
        val boxPos = "position:absolute;left:$leftPct;top:$topPct;width:$widthPct;height:$heightPct;"

        return when (el) {
            is PptxSlideElement.Shape -> {
                val transformParts = buildString {
                    if (el.rotationDeg != 0f) append("rotate(${el.rotationDeg}deg)")
                }
                val rotCss = if (transformParts.isNotEmpty()) "transform:$transformParts;transform-origin:center center;" else ""
                val sb = StringBuilder()
                sb.append("""<div style="$boxPos$rotCss">""")
                sb.append(renderPptxShapeSvg(el, "grad_${slideNum}_$elIdx"))
                if (el.paragraphs.isNotEmpty()) {
                    val vAlign = when (el.verticalAlign) {
                        "ctr" -> "justify-content:center;"
                        "b" -> "justify-content:flex-end;"
                        else -> if (el.verticalCenter) "justify-content:center;" else "justify-content:flex-start;"
                    }
                    val padT = String.format(Locale.US, "%.1f", (el.insetTopPt * ptToCanvasPx).coerceIn(0f, 36f))
                    val padR = String.format(Locale.US, "%.1f", (el.insetRightPt * ptToCanvasPx).coerceIn(0f, 48f))
                    val padB = String.format(Locale.US, "%.1f", (el.insetBottomPt * ptToCanvasPx).coerceIn(0f, 36f))
                    val padL = String.format(Locale.US, "%.1f", (el.insetLeftPt * ptToCanvasPx).coerceIn(0f, 48f))
                    val wrapCss = if (el.wrapText) "white-space:normal;overflow-wrap:break-word;word-break:break-word;" else "white-space:nowrap;"
                    sb.append("""<div style="position:absolute;inset:0;padding:${padT}px ${padR}px ${padB}px ${padL}px;display:flex;flex-direction:column;$vAlign $wrapCss overflow:hidden;">""")
                    for (p in el.paragraphs) {
                        sb.append(
                            renderPptxParagraphHtml(
                                para = p,
                                ptToCanvasPx = ptToCanvasPx,
                                fontScale = el.fontScale,
                                lineSpacingReduction = el.lineSpacingReduction
                            )
                        )
                    }
                    sb.append("</div>")
                }
                sb.append("</div>")
                sb.toString()
            }
            is PptxSlideElement.Image -> {
                val uri = bitmapToDataUri(el.bitmap, maxDim = imgMaxDim, jpegQuality = imgQuality) ?: return ""
                val rotCss = buildString {
                    if (el.rotationDeg != 0f) append("rotate(${el.rotationDeg}deg) ")
                    if (el.flipH) append("scaleX(-1) ")
                    if (el.flipV) append("scaleY(-1)")
                }.trim()
                val transform = if (rotCss.isNotEmpty()) "transform:$rotCss;" else ""
                """<img src="$uri" style="${boxPos}${transform}object-fit:contain;border-radius:4px;" alt=""/>"""
            }
            is PptxSlideElement.Table -> {
                val sb = StringBuilder()
                sb.append("""<div style="${boxPos}overflow:hidden;background:#FFFFFF;border-radius:4px;border:1px solid #CBD5E1;">""")
                sb.append("""<table style="width:100%;height:100%;border-collapse:collapse;table-layout:fixed;font-size:${String.format(Locale.US, "%.1f", 12f * ptToCanvasPx)}px;">""")
                if (el.columnWeights.isNotEmpty()) {
                    sb.append("<colgroup>")
                    el.columnWeights.forEach { w ->
                        sb.append("""<col style="width:${String.format(Locale.US, "%.2f", (w * 100f).coerceIn(3f, 97f))}%"/>""")
                    }
                    sb.append("</colgroup>")
                }
                el.rows.forEachIndexed { rIdx, row ->
                    sb.append("<tr>")
                    row.forEach { cell ->
                        if (cell.isMergedContinuation) return@forEach
                        val bg = cell.fillColorArgb?.let { toCssHex(it) }
                            ?: when {
                                rIdx == 0 && (el.firstRowHeader || !el.bandedRows) -> "#E2E8F0"
                                el.bandedRows && rIdx % 2 == 1 -> "#F8FAFC"
                                else -> "#FFFFFF"
                            }
                        val border = cell.borderColorArgb?.let { toCssHex(it) } ?: "#CBD5E1"
                        val vAlign = when (cell.verticalAlign) {
                            "t" -> "top"
                            "b" -> "bottom"
                            else -> "middle"
                        }
                        val colSpanAttr = if (cell.colSpan > 1) """ colspan="${cell.colSpan}"""" else ""
                        val rowSpanAttr = if (cell.rowSpan > 1) """ rowspan="${cell.rowSpan}"""" else ""
                        sb.append("""<td$colSpanAttr$rowSpanAttr style="background:$bg;border:1px solid $border;padding:${String.format(Locale.US, "%.1f", 4f * ptToCanvasPx)}px ${String.format(Locale.US, "%.1f", 6f * ptToCanvasPx)}px;vertical-align:$vAlign;overflow-wrap:break-word;word-break:break-word;">""")
                        cell.paragraphs.forEach { p ->
                            sb.append(renderPptxParagraphHtml(p, ptToCanvasPx = ptToCanvasPx))
                        }
                        sb.append("</td>")
                    }
                    sb.append("</tr>")
                }
                sb.append("</table></div>")
                sb.toString()
            }
            is PptxSlideElement.Chart -> renderPptxChartCardHtml(el, boxPos, isAr)
        }
    }

    private fun renderPptxShapeSvg(shape: PptxSlideElement.Shape, gradId: String): String {
        val fillAttr = when {
            shape.fillColorArgb != null && shape.gradientEndColorArgb != null -> "url(#$gradId)"
            shape.fillColorArgb != null -> toCssHex(shape.fillColorArgb)
            else -> "none"
        }
        val strokeAttr = shape.strokeColorArgb?.let { toCssHex(it) } ?: "none"
        val strokeW = if (shape.strokeColorArgb != null) shape.strokeWidthPt.coerceAtLeast(1f) else 0f
        val flipTransform = buildString {
            if (shape.flipH && shape.flipV) append("translate(100,100) scale(-1,-1)")
            else if (shape.flipH) append("translate(100,0) scale(-1,1)")
            else if (shape.flipV) append("translate(0,100) scale(1,-1)")
        }

        val defs = StringBuilder()
        if (shape.fillColorArgb != null && shape.gradientEndColorArgb != null) {
            defs.append(
                """<linearGradient id="$gradId" x1="0%" y1="0%" x2="0%" y2="100%"><stop offset="0%" stop-color="${toCssHex(shape.fillColorArgb)}"/><stop offset="100%" stop-color="${toCssHex(shape.gradientEndColorArgb)}"/></linearGradient>"""
            )
        }
        val markerColor = if (strokeAttr != "none") strokeAttr else "#334155"
        val arrowMarkerId = "${gradId}_arr"
        if (shape.kind == PptxShapeKind.LINE && (shape.hasHeadArrow || shape.hasTailArrow)) {
            defs.append(
                """<marker id="$arrowMarkerId" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M 0 1.5 L 10 5 L 0 8.5 z" fill="$markerColor"/></marker>"""
            )
        }

        val shapeGeom = when (shape.kind) {
            PptxShapeKind.LINE -> {
                val headAttr = if (shape.hasHeadArrow) """ marker-start="url(#$arrowMarkerId)"""" else ""
                val tailAttr = if (shape.hasTailArrow) """ marker-end="url(#$arrowMarkerId)"""" else ""
                val lineCoords = when {
                    shape.bounds.h > shape.bounds.w * 2.5f -> """x1="50" y1="1" x2="50" y2="99""""
                    shape.bounds.w > shape.bounds.h * 2.5f -> """x1="1" y1="50" x2="99" y2="50""""
                    else -> """x1="1" y1="1" x2="99" y2="99""""
                }
                """<line $lineCoords stroke="$markerColor" stroke-width="${max(strokeW, 2f)}" stroke-linecap="round" vector-effect="non-scaling-stroke"$headAttr$tailAttr/>"""
            }
            PptxShapeKind.ELLIPSE ->
                """<ellipse cx="50" cy="50" rx="49" ry="49" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.ROUND_RECT -> {
                val r = (shape.cornerRadiusRatio * 40f).coerceIn(3f, 24f)
                """<rect x="1" y="1" width="98" height="98" rx="$r" ry="$r" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            }
            PptxShapeKind.DIAMOND ->
                """<polygon points="50,1 99,50 50,99 1,50" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.TRIANGLE ->
                """<polygon points="50,2 98,98 2,98" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.RIGHT_ARROW ->
                """<polygon points="2,28 65,28 65,6 98,50 65,94 65,72 2,72" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.LEFT_ARROW ->
                """<polygon points="98,28 35,28 35,6 2,50 35,94 35,72 98,72" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.UP_ARROW ->
                """<polygon points="28,98 28,35 6,35 50,2 94,35 72,35 72,98" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.DOWN_ARROW ->
                """<polygon points="28,2 28,65 6,65 50,98 94,65 72,65 72,2" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
            PptxShapeKind.RECT, PptxShapeKind.OTHER ->
                """<rect x="0.5" y="0.5" width="99" height="99" fill="$fillAttr" stroke="$strokeAttr" stroke-width="$strokeW"/>"""
        }

        val groupOpen = if (flipTransform.isNotEmpty()) """<g transform="$flipTransform">""" else ""
        val groupClose = if (flipTransform.isNotEmpty()) "</g>" else ""
        val defsBlock = if (defs.isNotEmpty()) "<defs>$defs</defs>" else ""
        return """<svg viewBox="0 0 100 100" preserveAspectRatio="none" style="position:absolute;inset:0;width:100%;height:100%;overflow:visible;">$defsBlock$groupOpen$shapeGeom$groupClose</svg>"""
    }

    private fun renderPptxParagraphHtml(
        para: PptxParagraph,
        ptToCanvasPx: Float = 1f,
        fontScale: Float = 1f,
        lineSpacingReduction: Float = 0f
    ): String {
        val textAlign = when {
            para.align == OfficeTextAlign.CENTER -> "center"
            para.align == OfficeTextAlign.END -> if (para.isRtl) "left" else "right"
            para.align == OfficeTextAlign.JUSTIFY -> "justify"
            else -> if (para.isRtl) "right" else "left"
        }
        val dir = if (para.isRtl) "rtl" else "ltr"
        val baseMarginLeftPx = if (para.marginLeftPt > 0f) {
            para.marginLeftPt * ptToCanvasPx
        } else {
            para.indentLevel * 18f * ptToCanvasPx
        }
        val hangPx = (para.hangingIndentPt * ptToCanvasPx).coerceIn(-36f, 36f)
        val effectivePadStartPx = (baseMarginLeftPx + if (hangPx < 0f) -hangPx else 0f).coerceIn(0f, 120f)
        val textIndentPx = if (hangPx < 0f) hangPx else 0f
        val marginTopPx = (para.spaceBeforePt * ptToCanvasPx).coerceIn(0f, 32f)
        val marginBottomPx = (para.spaceAfterPt * ptToCanvasPx).coerceIn(0f, 32f)
        val effectiveLineHeight = (para.lineSpacingMultiplier - lineSpacingReduction).coerceIn(0.95f, 2.5f)
        val sb = StringBuilder()
        sb.append(
            """<p dir="$dir" style="margin:${String.format(Locale.US, "%.1f", marginTopPx)}px 0 ${String.format(Locale.US, "%.1f", marginBottomPx)}px 0;text-align:$textAlign;unicode-bidi:plaintext;padding-inline-start:${String.format(Locale.US, "%.1f", effectivePadStartPx)}px;text-indent:${String.format(Locale.US, "%.1f", textIndentPx)}px;line-height:${String.format(Locale.US, "%.2f", effectiveLineHeight)};">"""
        )
        if (!para.bullet.isNullOrBlank()) {
            val leadRun = para.runs.firstOrNull()
            val bulletCol = leadRun?.colorArgb?.let { toCssHex(it) } ?: "#111827"
            val bulletSz = ((leadRun?.fontSizeSp ?: 14f) * ptToCanvasPx * fontScale).coerceIn(8f, 72f)
            sb.append(
                """<span style="color:$bulletCol;font-weight:700;font-size:${String.format(Locale.US, "%.1f", bulletSz)}px;margin-inline-end:${String.format(Locale.US, "%.1f", 6f * ptToCanvasPx)}px;">${escapeHtml(para.bullet)}</span>"""
            )
        }
        val safeFontScale = fontScale.coerceIn(0.45f, 1.35f)
        for (run in para.runs) {
            val fw = if (run.bold) "700" else "400"
            val fs = if (run.italic) "italic" else "normal"
            val decorations = buildList {
                if (run.underline) add("underline")
                if (run.strike) add("line-through")
            }.joinToString(" ").ifBlank { "none" }
            val sz = (run.fontSizeSp * ptToCanvasPx * safeFontScale).coerceIn(7.5f, 84f)
            val fontFamilyCss = run.fontFamily?.takeIf { it.isNotBlank() }?.let { raw ->
                val sanitized = escapeHtml(raw.replace("'", "").replace("\"", "").trim())
                "font-family:'$sanitized','Noto Sans Arabic','Noto Sans',sans-serif;"
            } ?: ""
            val escapedText = escapeHtml(run.text).replace("\n", "<br/>")
            val contentHtml = if (
                para.isRtl &&
                run.text.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                run.text.none { it in '\u0600'..'\u06FF' }
            ) {
                """<bdi dir="ltr">$escapedText</bdi>"""
            } else {
                escapedText
            }
            sb.append(
                """<span style="${fontFamilyCss}font-weight:$fw;font-style:$fs;text-decoration:$decorations;font-size:${String.format(Locale.US, "%.1f", sz)}px;color:${toCssHex(run.colorArgb)};">$contentHtml</span>"""
            )
        }
        sb.append("</p>")
        return sb.toString()
    }

    private fun renderPptxChartCardHtml(chart: PptxSlideElement.Chart, boxPos: String, isAr: Boolean): String {
        val defaultTitle = if (isAr) "مخطط بياني" else com.example.core.uiLabel("Chart")
        val chartHeading = escapeHtml(chart.title.ifBlank { chart.seriesName.ifBlank { defaultTitle } })
        if (chart.values.isEmpty()) {
            val emptyLabel = if (isAr) "لا توجد بيانات رقمية معروضة" else com.example.core.uiLabel("No numeric chart series")
            return """
<div style="${boxPos}background:#FFFFFF;border:1px solid #CBD5E1;border-radius:8px;padding:10px;display:flex;flex-direction:column;justify-content:space-between;">
  <div style="font-size:13px;font-weight:700;color:#0F172A;margin-bottom:6px;">$chartHeading</div>
  <div style="flex:1;display:flex;align-items:center;justify-content:center;font-size:11px;color:#64748B;text-align:center;">$emptyLabel</div>
</div>
""".trimIndent()
        }
        val palette = listOf("#2563EB", "#0EA5E9", "#10B981", "#F59E0B", "#8B5CF6", "#EC4899")
        val maxVal = (chart.values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val svgContent = StringBuilder()

        if (chart.chartKind == "PIE") {
            val total = chart.values.sum().coerceAtLeast(1f)
            var startDeg = -90.0
            chart.values.take(6).forEachIndexed { i, v ->
                val sweep = (v / total) * 360.0
                val endDeg = startDeg + sweep
                val x1 = 50 + 40 * cos(startDeg * PI / 180.0)
                val y1 = 50 + 40 * sin(startDeg * PI / 180.0)
                val x2 = 50 + 40 * cos(endDeg * PI / 180.0)
                val y2 = 50 + 40 * sin(endDeg * PI / 180.0)
                val largeArc = if (sweep > 180.0) 1 else 0
                val col = palette[i % palette.size]
                svgContent.append("""<path d="M50,50 L$x1,$y1 A40,40 0 $largeArc,1 $x2,$y2 Z" fill="$col"/>""")
                startDeg = endDeg
            }
        } else if (chart.chartKind == "LINE") {
            val pts = chart.values.take(16)
            val count = pts.size
            val denom = (count - 1).coerceAtLeast(1)
            val lineColor = palette[0]
            val coords = pts.mapIndexed { i, v ->
                val x = 8f + (i.toFloat() / denom.toFloat()) * 84f
                val y = 88f - ((v / maxVal) * 74f).coerceIn(0f, 74f)
                x to y
            }
            val pointsAttr = coords.joinToString(" ") { (x, y) ->
                "${String.format(Locale.US, "%.1f", x)},${String.format(Locale.US, "%.1f", y)}"
            }
            svgContent.append("""<line x1="6" y1="88" x2="94" y2="88" stroke="#CBD5E1" stroke-width="1"/>""")
            svgContent.append("""<polyline fill="none" stroke="$lineColor" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round" points="$pointsAttr"/>""")
            coords.forEach { (x, y) ->
                svgContent.append("""<circle cx="${String.format(Locale.US, "%.1f", x)}" cy="${String.format(Locale.US, "%.1f", y)}" r="2.8" fill="$lineColor"/>""")
            }
        } else {
            val count = chart.values.size.coerceAtLeast(1).coerceAtMost(10)
            val slotW = 100f / count
            chart.values.take(10).forEachIndexed { i, v ->
                val h = ((v / maxVal) * 78f).coerceIn(3f, 78f)
                val x = i * slotW + slotW * 0.2f
                val w = slotW * 0.6f
                val y = 90f - h
                svgContent.append("""<rect x="$x" y="$y" width="$w" height="$h" rx="2" fill="${palette[i % palette.size]}"/>""")
            }
        }

        return """
<div style="${boxPos}background:#FFFFFF;border:1px solid #CBD5E1;border-radius:8px;padding:10px;display:flex;flex-direction:column;">
  <div style="font-size:13px;font-weight:700;color:#0F172A;margin-bottom:6px;">$chartHeading</div>
  <svg viewBox="0 0 100 100" preserveAspectRatio="none" style="flex:1;width:100%;">$svgContent</svg>
</div>
""".trimIndent()
    }

    // ---------- Excel (XLSX) Interactive Sticky Spreadsheet HTML ----------

    fun buildXlsxHtml(
        sheet: XlsxSheet,
        isSystemDark: Boolean,
        isAr: Boolean,
        zoomScale: Float = 1f
    ): String {
        val gridBg = if (isSystemDark) "#141820" else "#FFFFFF"
        val headerBg = if (isSystemDark) "#1E2532" else "#F1F5F9"
        val rowNumBg = if (isSystemDark) "#1A202B" else "#F8FAFC"
        val headerText = if (isSystemDark) "#CBD5E1" else "#334155"
        val gridLine = if (isSystemDark) "#2D3748" else "#CBD5E1"
        val borderAccent = if (isSystemDark) "#94A3B8" else "#475569"
        val defaultInk = if (isSystemDark) "#E2E8F0" else "#0F172A"

        val visibleRows = (0 until sheet.rowCount.coerceAtLeast(1)).filter { it !in sheet.hiddenRows }
        val visibleCols = (0 until sheet.colCount.coerceAtLeast(1)).filter { it !in sheet.hiddenCols }

        val mergedByCoord = HashMap<Long, XlsxMergedRange>()
        for (m in sheet.mergedRanges) {
            for (r in m.startRow..m.endRow) {
                for (c in m.startCol..m.endCol) {
                    mergedByCoord[XlsxSheet.cellKey(r, c)] = m
                }
            }
        }

        val scalePct = (zoomScale.coerceIn(0.7f, 1.85f) * 100f).roundToInt()
        val rowNumW = (44f * zoomScale.coerceIn(0.8f, 1.3f)).roundToInt()

        val sb = StringBuilder()
        sb.append("""<table class="wps-sheet" id="wps-sheet-table"><colgroup><col style="width:${rowNumW}px"/>""")
        for (c in visibleCols) {
            val colW = ((sheet.columnWidthsDp[c] ?: 112f) * zoomScale).roundToInt()
            sb.append("""<col style="width:${colW}px"/>""")
        }
        sb.append("</colgroup>")

        // Header row: top-left corner + A, B, C...
        sb.append("<thead><tr><th class=\"corner-hdr\">#</th>")
        var stickyLeftPx = rowNumW
        visibleCols.forEachIndexed { visColIdx, c ->
            val colW = ((sheet.columnWidthsDp[c] ?: 112f) * zoomScale).roundToInt()
            val frozenColCss = if (visColIdx < sheet.frozenCols) {
                val left = stickyLeftPx
                stickyLeftPx += colW
                "left:${left}px;z-index:25;"
            } else ""
            sb.append("""<th class="col-hdr" style="$frozenColCss">${XlsxSheet.columnLabel(c)}</th>""")
        }
        sb.append("</tr></thead><tbody>")

        var stickyTopPx = 30
        for ((visRowIdx, r) in visibleRows.withIndex()) {
            val rowH = ((sheet.rowHeightsDp[r] ?: 32f) * zoomScale).roundToInt()
            val isFrozenRow = visRowIdx < sheet.frozenRows
            val frozenRowTop = stickyTopPx
            if (isFrozenRow) stickyTopPx += rowH

            sb.append("""<tr style="min-height:${rowH}px;">""")
            sb.append("""<th class="row-hdr" style="${if (isFrozenRow) "top:${frozenRowTop}px;z-index:24;" else ""}">${r + 1}</th>""")

            var cellLeftPx = rowNumW
            var colPos = 0
            while (colPos < visibleCols.size) {
                val c = visibleCols[colPos]
                val colW = ((sheet.columnWidthsDp[c] ?: 112f) * zoomScale).roundToInt()
                val merge = mergedByCoord[XlsxSheet.cellKey(r, c)]
                if (merge != null && (r > merge.startRow || c > merge.startCol)) {
                    if (colPos < sheet.frozenCols) cellLeftPx += colW
                    colPos++
                    continue
                }
                val colSpan = if (merge != null) {
                    (merge.startCol..merge.endCol).count { it in visibleCols }.coerceAtLeast(1)
                } else 1
                val rowSpan = if (merge != null) {
                    (merge.startRow..merge.endRow).count { it in visibleRows }.coerceAtLeast(1)
                } else 1

                val cell = sheet.cellAt(r, c)
                val isFrozenCol = colPos < sheet.frozenCols && colSpan == 1
                val frozenStyles = buildString {
                    if (isFrozenRow && isFrozenCol) {
                        append("position:sticky;top:${frozenRowTop}px;left:${cellLeftPx}px;z-index:22;")
                    } else if (isFrozenRow) {
                        append("position:sticky;top:${frozenRowTop}px;z-index:18;")
                    } else if (isFrozenCol) {
                        append("position:sticky;left:${cellLeftPx}px;z-index:18;")
                    }
                    if (isFrozenRow && visRowIdx == sheet.frozenRows - 1) {
                        append("box-shadow:0 2px 3px rgba(0,0,0,0.08);")
                    }
                }
                if (colPos < sheet.frozenCols) cellLeftPx += colW

                val cellStyle = StringBuilder(frozenStyles)
                val bgHex = cell?.fillColorArgb?.let { toCssHex(it) } ?: gridBg
                cellStyle.append("background:$bgHex;")

                val inkHex = if (cell?.textColorArgb != null) {
                    if (cell.fillColorArgb != null) toCssHex(cell.textColorArgb)
                    else contrastSafeCssHex(cell.textColorArgb, isSystemDark, defaultInk)
                } else defaultInk
                cellStyle.append("color:$inkHex;")

                if (cell?.isBold == true) cellStyle.append("font-weight:700;")
                if (cell?.isItalic == true) cellStyle.append("font-style:italic;")
                val align = when (cell?.align) {
                    OfficeTextAlign.CENTER -> "center"
                    OfficeTextAlign.END -> "right"
                    else -> "left"
                }
                cellStyle.append("text-align:$align;")
                if (cell?.wrapText == true) {
                    cellStyle.append("white-space:pre-wrap;word-break:break-word;")
                } else {
                    cellStyle.append("white-space:nowrap;overflow:hidden;text-overflow:ellipsis;")
                }
                if (cell?.hasTopBorder == true) cellStyle.append("border-top:1.5px solid $borderAccent;")
                if (cell?.hasBottomBorder == true) cellStyle.append("border-bottom:1.5px solid $borderAccent;")
                if (cell?.hasLeftBorder == true) cellStyle.append("border-left:1.5px solid $borderAccent;")
                if (cell?.hasRightBorder == true) cellStyle.append("border-right:1.5px solid $borderAccent;")

                val spanAttrs = buildString {
                    if (colSpan > 1) append(""" colspan="$colSpan"""")
                    if (rowSpan > 1) append(""" rowspan="$rowSpan"""")
                }
                val textHtml = escapeHtml(cell?.displayText.orEmpty())
                sb.append("""<td$spanAttrs dir="auto" data-row="$r" data-col="$c" style="unicode-bidi:plaintext;$cellStyle" onclick="selectCell(this, $r, $c)">$textHtml</td>""")
                colPos++
            }
            sb.append("</tr>")
        }
        sb.append("</tbody></table>")

        return """
<!DOCTYPE html>
<html lang="${if (isAr) "ar" else "en"}">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=4.0, user-scalable=yes"/>
<style>
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body {
    margin: 0; padding: 0;
    background: $gridBg;
    color: $defaultInk;
    font-family: 'Noto Sans Arabic', 'Noto Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
    font-size: ${scalePct}%;
    overflow-anchor: none;
    overscroll-behavior: none;
    touch-action: pan-x pan-y pinch-zoom;
  }
  .wps-sheet-scroll {
    width: max-content;
    min-width: 100%;
  }
  table.wps-sheet {
    border-collapse: separate;
    border-spacing: 0;
    table-layout: fixed;
    background: $gridBg;
  }
  table.wps-sheet th.corner-hdr {
    position: sticky;
    top: 0; left: 0; z-index: 35;
    background: $headerBg;
    color: $headerText;
    border-right: 1px solid $gridLine;
    border-bottom: 1px solid $gridLine;
    height: 30px;
    font-size: 11px;
  }
  table.wps-sheet th.col-hdr {
    position: sticky;
    top: 0; z-index: 20;
    background: $headerBg;
    color: $headerText;
    border-right: 1px solid $gridLine;
    border-bottom: 1px solid $gridLine;
    height: 30px;
    font-size: 11px;
    font-weight: 700;
    text-align: center;
  }
  table.wps-sheet th.row-hdr {
    position: sticky;
    left: 0; z-index: 19;
    background: $rowNumBg;
    color: $headerText;
    border-right: 1px solid $gridLine;
    border-bottom: 1px solid $gridLine;
    font-size: 11px;
    font-weight: 600;
    text-align: center;
  }
  table.wps-sheet td {
    border-right: 1px solid $gridLine;
    border-bottom: 1px solid $gridLine;
    padding: 5px 7px;
    font-size: 12.5px;
    height: 32px;
    vertical-align: middle;
    cursor: pointer;
  }
  table.wps-sheet tr:has(td.wps-cell-selected) th.row-hdr { box-shadow: inset 3px 0 #2563EB; }
  table.wps-sheet td.wps-cell-selected {
    outline: 2px solid #2563EB;
    box-shadow: inset 0 0 0 100px rgba(37,99,235,.10);
    outline-offset: -2px;
    z-index: 12;
  }
  mark.wps-hit { background: #FDE047; color: #0F172A; border-radius: 2px; }
  mark.wps-hit.active { background: #FB923C; outline: 2px solid #EA580C; }
</style>
</head>
<body>
<div class="wps-sheet-scroll">
$sb
</div>
<script>
function selectCell(td, row, col) {
  document.querySelectorAll('td.wps-cell-selected').forEach(function(el) {
    el.classList.remove('wps-cell-selected');
  });
  td.classList.add('wps-cell-selected');
  if (window.OfficeBridge && window.OfficeBridge.onCellSelected) {
    window.OfficeBridge.onCellSelected(row, col);
  }
}
${sharedSearchAndBridgeJs()}
</script>
</body>
</html>
""".trimIndent()
    }

    private fun sharedSearchAndBridgeJs(): String = """
var __wpsHits = [];
var __wpsCur = 0;
function wpsClearSearch() {
  document.querySelectorAll('mark.wps-hit').forEach(function(m) {
    var p = m.parentNode;
    if (p) {
      p.replaceChild(document.createTextNode(m.textContent || ''), m);
      p.normalize();
    }
  });
  __wpsHits = [];
  __wpsCur = 0;
}
function wpsSearch(q) {
  wpsClearSearch();
  if (!q || !q.trim()) {
    if (window.OfficeBridge && window.OfficeBridge.onSearchResults) {
      window.OfficeBridge.onSearchResults(0, 0);
    }
    return;
  }
  var needle = q.trim().toLowerCase();
  var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
  var nodes = [];
  var n;
  while ((n = walker.nextNode())) {
    if (n.parentElement && (n.parentElement.tagName === 'SCRIPT' || n.parentElement.tagName === 'STYLE')) continue;
    if (n.nodeValue && n.nodeValue.toLowerCase().indexOf(needle) !== -1) nodes.push(n);
  }
  nodes.forEach(function(textNode) {
    var text = textNode.nodeValue;
    var lower = text.toLowerCase();
    var idx = lower.indexOf(needle);
    if (idx === -1) return;
    var frag = document.createDocumentFragment();
    var pos = 0;
    while (idx !== -1 && __wpsHits.length < 300) {
      if (idx > pos) frag.appendChild(document.createTextNode(text.slice(pos, idx)));
      var mark = document.createElement('mark');
      mark.className = 'wps-hit';
      mark.textContent = text.slice(idx, idx + needle.length);
      frag.appendChild(mark);
      __wpsHits.push(mark);
      pos = idx + needle.length;
      idx = lower.indexOf(needle, pos);
    }
    if (pos < text.length) frag.appendChild(document.createTextNode(text.slice(pos)));
    if (textNode.parentNode) textNode.parentNode.replaceChild(frag, textNode);
  });
  if (__wpsHits.length > 0) wpsJumpMatch(0);
  else if (window.OfficeBridge && window.OfficeBridge.onSearchResults) {
    window.OfficeBridge.onSearchResults(0, 0);
  }
}
function wpsJumpMatch(idx) {
  if (!__wpsHits.length) return;
  __wpsHits.forEach(function(h) { h.classList.remove('active'); });
  __wpsCur = ((idx % __wpsHits.length) + __wpsHits.length) % __wpsHits.length;
  var active = __wpsHits[__wpsCur];
  active.classList.add('active');
  active.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'center' });
  if (window.OfficeBridge && window.OfficeBridge.onSearchResults) {
    window.OfficeBridge.onSearchResults(__wpsHits.length, __wpsCur + 1);
  }
}
""".trimIndent()

    internal fun toCssHex(argb: Int): String =
        String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    private fun contrastSafeCssHex(argb: Int, isDark: Boolean, fallbackHex: String): String {
        if (!isDark) return toCssHex(argb)
        val r = AndroidColor.red(argb) / 255f
        val g = AndroidColor.green(argb) / 255f
        val b = AndroidColor.blue(argb) / 255f
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        return if (luminance < 0.28f) fallbackHex else toCssHex(argb)
    }

    internal fun escapeHtml(raw: String): String = buildString(raw.length + 12) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private fun escapeHtmlAttr(raw: String): String = escapeHtml(raw)

    internal fun sanitizeHref(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("mailto:", ignoreCase = true)
        ) trimmed else null
    }

    private fun adaptiveImageBudget(imageCount: Int, defaultMaxDim: Int): Pair<Int, Int> = when {
        imageCount <= 4 -> defaultMaxDim to 85
        imageCount <= 15 -> minOf(defaultMaxDim, 960) to 78
        imageCount <= 40 -> minOf(defaultMaxDim, 680) to 70
        else -> minOf(defaultMaxDim, 500) to 65
    }

    private fun bitmapToDataUri(bitmap: Bitmap, maxDim: Int, jpegQuality: Int = 85): String? {
        if (bitmap.isRecycled) return null
        return runCatching {
            val scale = minOf(
                maxDim.toFloat() / bitmap.width.coerceAtLeast(1),
                maxDim.toFloat() / bitmap.height.coerceAtLeast(1),
                1f
            )
            val target = if (scale < 0.98f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else bitmap
            val baos = ByteArrayOutputStream()
            val fmt = if (target.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val mime = if (fmt == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg"
            target.compress(fmt, jpegQuality.coerceIn(55, 95), baos)
            if (target !== bitmap && !target.isRecycled) target.recycle()
            "data:$mime;base64,${Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)}"
        }.getOrNull()
    }
}
