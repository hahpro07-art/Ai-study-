package com.example.ui.components

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

/* Lucide icons, converted from https://github.com/lucide-icons/lucide
ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

---

The following Lucide icons are derived from the Feather project:

airplay, alert-circle, alert-octagon, alert-triangle, aperture, arrow-down-circle, arrow-down-left, arrow-down-right, arrow-down, arrow-left-circle, arrow-left, arrow-right-circle, arrow-right, arrow-up-circle, arrow-up-left, arrow-up-right, arrow-up, at-sign, calendar, cast, check, chevron-down, chevron-left, chevron-right, chevron-up, chevrons-down, chevrons-left, chevrons-right, chevrons-up, circle, clipboard, clock, code, columns, command, compass, corner-down-left, corner-down-right, corner-left-down, corner-left-up, corner-right-down, corner-right-up, corner-up-left, corner-up-right, crosshair, database, divide-circle, divide-square, dollar-sign, download, external-link, feather, frown, hash, headphones, help-circle, info, italic, key, layout, life-buoy, link-2, link, loader, lock, log-in, log-out, maximize, meh, minimize, minimize-2, minus-circle, minus-square, minus, monitor, moon, more-horizontal, more-vertical, move, music, navigation-2, navigation, octagon, pause-circle, percent, plus-circle, plus-square, plus, power, radio, rss, search, server, share, shopping-bag, sidebar, smartphone, smile, square, table-2, tablet, target, terminal, trash-2, trash, triangle, tv, type, upload, x-circle, x-octagon, x-square, x, zoom-in, zoom-out

The MIT License (MIT) (for the icons listed above)

Copyright (c) 2013-present Cole Bemis

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

*/
internal object ReaderIcons {
    private fun lineIcon(name: String, vararg paths: String) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (d in paths) addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            )
        }.build()

    val Recordings by lazy { lineIcon("recordings", "M9 4a3 3 0 0 1 6 0v8a3 3 0 0 1-6 0Z", "M5 11v1a7 7 0 0 0 14 0v-1M12 19v3M9 22h6") }
    val Video by lazy { lineIcon("video", "M3 5h12v14H3Z", "M15 9l6-3v12l-6-3") }
    val Layers by lazy { lineIcon("layers", "M12 3 22 9 12 15 2 9Z", "M2 13l10 6 10-6M2 17l10 6 10-6") }
    val Pages by lazy { lineIcon("pages", "M3 3h18v18H3Z", "M9 3v18M5 7h2M5 12h2M5 17h2") }
    val PageDesign by lazy { lineIcon("page-design", "M4 3h11l5 5v13H4Z", "M15 3v5h5M8 15h8M12 11v8") }
    val Chat by lazy { lineIcon("chat", "M4 4H20Q22 4 22 6V15Q22 17 20 17H10L4 21V17Q2 17 2 15V6Q2 4 4 4Z", "M7 9H17M7 13H13") }
    val Prompt by lazy { lineIcon("prompt", "M10 4Q11 12 19 13Q11 14 10 22Q9 14 1 13Q9 12 10 4Z", "M19 2V8M16 5H22") }
    val Send by lazy { lineIcon("send", "M2 3L22 12L2 21L5 12Z", "M5 12H21") }
    val Bell by lazy { lineIcon("bell",
        "M5 10C5 1 19 1 19 10V13L21 17H3L5 13Z", "M10 20Q12 22 14 20") }
    val Folder by lazy { lineIcon("folder",
        "M3 7Q3 4 6 4H10L13 7H19Q21 7 21 9V18Q21 20 19 20H5Q3 20 3 18Z") }
    val FolderOpen by lazy { lineIcon("open-folder",
        "M3 18V6Q3 4 5 4H10L13 7H19Q21 7 21 9", "M3 19L6 11H22L19 20H4Z") }
    val Update by lazy { lineIcon("update",
        "M5 6A9 9 0 1 1 3 14", "M5 2V7H10", "M12 9V16M9 13L12 16L15 13") }
    val Type by lazy { lineIcon("type",
        "M12 4v16",
        "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2",
        "M9 20h6") }
    val SlidersHorizontal by lazy { lineIcon("sliders-horizontal",
        "M10 5H3",
        "M12 19H3",
        "M14 3v4",
        "M16 17v4",
        "M21 12h-9",
        "M21 19h-5",
        "M21 5h-7",
        "M8 10v4",
        "M8 12H3") }
    val Plus by lazy { lineIcon("plus",
        "M5 12h14",
        "M12 5v14") }
    val Search by lazy { lineIcon("search",
        "m21 21-4.34-4.34",
        "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z") }
    val Image by lazy { lineIcon("image",
        "M5 3h14q2 0 2 2v14q0 2 -2 2h-14q-2 0 -2 -2v-14q0 -2 2 -2Z",
        "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z",
        "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21") }
    val PageCapture by lazy { lineIcon("scan",
        "M4 7V5a1 1 0 0 1 1-1h2", "M17 4h2a1 1 0 0 1 1 1v2",
        "M20 17v2a1 1 0 0 1-1 1h-2", "M7 20H5a1 1 0 0 1-1-1v-2",
        "M8 8h8v8H8Z") }
    val PenGesture by lazy { lineIcon("pen-gesture",
        "M13 5l6 6", "M4 18l2-5L17 2l5 5-11 11-7 2Z",
        "M3 6q3-4 7-2", "M2 10l1-4 4 1", "M14 21q4 1 7-3") }
    val Ellipsis by lazy { lineIcon("ellipsis",
        "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z",
        "M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z",
        "M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z") }
    val FileDown by lazy { lineIcon("file-down",
        "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z",
        "M14 2v5a1 1 0 0 0 1 1h5",
        "M12 18v-6",
        "m9 15 3 3 3-3") }
    val FolderPlus by lazy { lineIcon("folder-plus",
        "M12 10v6",
        "M9 13h6",
        "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z") }
    val FileInput by lazy { lineIcon("file-input",
        "M14 2v5a1 1 0 0 0 1 1h5",
        "M4 11V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.706.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-1",
        "M4 15h8",
        "m9 18 3-3-3-3") }
    val Presentation by lazy { lineIcon("presentation",
        "M2 3h20",
        "M21 3v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V3",
        "m7 21 5-5 5 5") }
    val NotebookPen by lazy { lineIcon("notebook-pen",
        "M13.4 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7.4",
        "M2 6h4",
        "M2 10h4",
        "M2 14h4",
        "M2 18h4",
        "M21.378 5.626a1 1 0 1 0-3.004-3.004l-5.01 5.012a2 2 0 0 0-.506.854l-.837 2.87a.5.5 0 0 0 .62.62l2.87-.837a2 2 0 0 0 .854-.506z") }
    val FilePenLine by lazy { lineIcon("file-pen-line",
        "M14.364 13.634a2 2 0 0 0-.506.854l-.837 2.87a.5.5 0 0 0 .62.62l2.87-.837a2 2 0 0 0 .854-.506l4.013-4.009a1 1 0 0 0-3.004-3.004z",
        "M14.487 7.858A1 1 0 0 1 14 7V2",
        "M20 19.645V20a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l2.516 2.516",
        "M8 18h1") }
    val KeyRound by lazy { lineIcon("key-round",
        "M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.172a2 2 0 0 0 1.414-.586l.814-.814a6.5 6.5 0 1 0-4-4z",
        "M16 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z") }
    val BrainCircuit by lazy { lineIcon("brain-circuit",
        "M12 13h4",
        "M12 18h6a2 2 0 0 1 2 2v1",
        "M12 8h8",
        "M12 9a4.17 4.17 0 0 1-3 4",
        "M16 8V5a2 2 0 0 1 2-2",
        "M6 18a4 4 0 0 1-2-7.465",
        "M6.004 5.125a4 4 0 0 0-2.526 5.77",
        "M6.294 6.294A3 3 0 1 1 12 5v13a4 4 0 1 1-7.967-.518",
        "M15.5 13a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z",
        "M17.5 3a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z",
        "M19.5 21a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z",
        "M19.5 8a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z") }
    val ArrowRightLeft by lazy { lineIcon("swap-panes",
        "M3 11V10Q3 7 6 7H20L16 3M20 7L16 11",
        "M21 13V14Q21 17 18 17H4L8 21M4 17L8 13") }
    val Settings2 by lazy { lineIcon("settings-2",
        "M14 17H5",
        "M19 7h-9",
        "M14 17a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
        "M4 7a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z") }
    val ArrowLeft by lazy { lineIcon("arrow-left",
        "m12 19-7-7 7-7",
        "M19 12H5") }
    val PencilLine by lazy { lineIcon("pencil-line",
        "M13 21h8",
        "m15 5 4 4",
        "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z") }
    val ScanText by lazy { lineIcon("scan-text",
        "M3 7V5a2 2 0 0 1 2-2h2",
        "M17 3h2a2 2 0 0 1 2 2v2",
        "M21 17v2a2 2 0 0 1-2 2h-2",
        "M7 21H5a2 2 0 0 1-2-2v-2",
        "M7 8h8",
        "M7 12h10",
        "M7 16h6") }
    val FolderInput by lazy { lineIcon("folder-input",
        "M2 13h8",
        "M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1",
        "m7 16 3-3-3-3") }
    val Printer by lazy { lineIcon("printer",
        "M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2",
        "M6 9V3a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v6",
        "M7 14h10q1 0 1 1v6q0 1 -1 1h-10q-1 0 -1 -1v-6q0 -1 1 -1Z") }
    val Share2 by lazy { lineIcon("share-2",
        "M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
        "M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
        "M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
        "M8.59 13.51L15.42 17.49",
        "M15.41 6.51L8.59 10.49") }
    val Copy by lazy { lineIcon("copy",
        "M10 8h10q2 0 2 2v10q0 2 -2 2h-10q-2 0 -2 -2v-10q0 -2 2 -2Z",
        "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2") }
    val Hand by lazy { lineIcon("hand",
        "M18 11V6a2 2 0 0 0-2-2 2 2 0 0 0-2 2",
        "M14 10V4a2 2 0 0 0-2-2 2 2 0 0 0-2 2v2",
        "M10 10.5V6a2 2 0 0 0-2-2 2 2 0 0 0-2 2v8",
        "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15") }
    val BookOpen by lazy { lineIcon("book-open",
        "M12 5v16",
        "M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0-1.999-2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0-4-2H4a2 2 0 0 0-2 2v12a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2 5 5 0 0 1 4-2z") }
    val Grid2x2 by lazy { lineIcon("grid-2x2",
        "M12 3v18",
        "M3 12h18",
        "M5 3h14q2 0 2 2v14q0 2 -2 2h-14q-2 0 -2 -2v-14q0 -2 2 -2Z") }
    val X by lazy { lineIcon("x",
        "M18 6 6 18",
        "m6 6 12 12") }
    val Undo by lazy { lineIcon("undo", "M9 4L3 10L9 16M3 10H14C19 10 21 13 21 19") }
    val Redo by lazy { lineIcon("redo", "M15 4L21 10L15 16M21 10H10C5 10 3 13 3 19") }
    val Maximize by lazy { lineIcon("expand-view",
        "M4 10V4H10M4 4L10 10M14 14L20 20M14 20H20V14",
        "M15 4H18Q20 4 20 6V9M4 15V18Q4 20 6 20H9") }
    val Minimize by lazy { lineIcon("restore-view",
        "M4 4L10 10M4 10H10V4M20 20L14 14M20 14H14V20",
        "M15 4H18Q20 4 20 6V9M4 15V18Q4 20 6 20H9") }
    val KeepAwake by lazy { lineIcon("keep-awake",
        "M7 12A5 5 0 1 0 17 12A5 5 0 1 0 7 12Z",
        "M12 2V4M12 20V22M2 12H4M20 12H22M5 5L6.5 6.5M17.5 17.5L19 19M5 19L6.5 17.5M17.5 6.5L19 5") }
    val Night by lazy { lineIcon("night-reading",
        "M10 3A9 9 0 1 0 21 14A8.5 8.5 0 0 1 10 3Z",
        "M18 3V9M15 6H21") }
    val InkOptions by lazy { lineIcon("ink-options",
        "M3 17L6 8L14 4L20 10L16 18L7 21ZM3 17L10 13M14 4L16 2L22 8L20 10",
        "M10 12A1.5 1.5 0 1 0 13 12A1.5 1.5 0 1 0 10 12Z") }
    val NewChat by lazy { lineIcon("start-chat",
        "M13 4H7Q3 4 3 8V17Q3 21 7 21H16Q20 21 20 17V12",
        "M9 15L10 11L19 2L22 5L13 14Z") }
    val Tune by lazy { lineIcon("tune-options",
        "M3 7H6M12 7H21M3 17H12M18 17H21",
        "M6 7A3 3 0 1 0 12 7A3 3 0 1 0 6 7ZM12 17A3 3 0 1 0 18 17A3 3 0 1 0 12 17Z") }
    val Check by lazy { lineIcon("check",
        "M20 6 9 17l-5-5") }
    val Trash by lazy { lineIcon("trash",
        "M10 11v6",
        "M14 11v6",
        "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
        "M3 6h18",
        "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2") }
}
