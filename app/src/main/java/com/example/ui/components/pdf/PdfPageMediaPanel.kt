package com.example.ui.components.pdf

import android.Manifest
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalConfiguration
import android.os.Build
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.*
import com.example.ui.components.KnowraAlert
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class PageRecorder {
    private var recorder: MediaRecorder? = null
    private var temporary: File? = null
    private var output: File? = null
    @Suppress("DEPRECATION")
    fun start(context: Context, target: File) {
        check(recorder == null)
        val temp = File(target.parentFile, target.name + ".tmp")
        output = target; temporary = temp
        val engine = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = engine
        try {
            engine.setAudioSource(MediaRecorder.AudioSource.MIC)
            engine.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            engine.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            engine.setAudioEncodingBitRate(96000)
            engine.setAudioSamplingRate(44100)
            engine.setMaxFileSize(ReaderMediaAttachment.MAX_AUDIO_BYTES)
            engine.setOutputFile(temp.absolutePath)
            engine.prepare()
            engine.start()
        } catch (e: Exception) { cancel(); throw e }
    }
    fun pause(value: Boolean) {
        if (value) recorder?.pause() else recorder?.resume()
    }
    fun stop(): File? {
        val engine = recorder ?: return null
        recorder = null
        val temp = temporary; val final = output
        temporary = null; output = null
        val stopped = runCatching { engine.stop() }.isSuccess
        runCatching { engine.release() }
        return if (stopped && temp != null && final != null && temp.length() > 16 && temp.renameTo(final)) final
            else { temp?.delete(); null }
    }
    fun cancel() {
        recorder?.let { runCatching { it.stop() }; runCatching { it.release() } }
        recorder = null; temporary?.delete(); temporary = null; output = null
    }
}

/** Media stays attached to the page selected when recording/import starts. There is no transcription. */
@Composable
internal fun PdfPageMediaPanel(
    file: PdfFileEntity, page: Int, annotations: List<PdfPageAnnotation>, isAr: Boolean, mode: String, onEdit: (PdfPageAnnotation) -> Unit,
    onAdd: (PdfPageAnnotation) -> Unit, onDelete: (List<PdfPageAnnotation>) -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val recorder = remember(file.id, page) { PageRecorder() }
    var recording by remember { mutableStateOf(false) }
    var started by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf("") }
    var play by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    var renaming by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    var remove by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    var editingVideo by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    val latestAdd by rememberUpdatedState(onAdd)
    fun attach(target: File) { latestAdd(ReaderMediaAttachment.annotation(file.subjectId, file.id, page, target)) }
    fun stop() {
        if (!recording) return
        recording = false
        val target = recorder.stop()
        if (target != null) attach(target) else error = if (isAr) "التسجيل قصير جدًا أو تعذّر حفظه." else "Recording was too short or could not be saved."
    }
    fun start() {
        try {
            recorder.start(context, ReaderMediaAttachment.allocate(context, file.id, "m4a"))
            started = android.os.SystemClock.elapsedRealtime(); elapsed = 0L; recording = true; error = ""
        } catch (_: Exception) {
            error = if (isAr) "تعذّر بدء التسجيل." else "Could not start recording."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else error = if (isAr) "تحتاج إذن الميكروفون للتسجيل." else "Microphone permission is required."
    }
    var pausedAt by remember { mutableLongStateOf(0L) }
    var requesting by remember { mutableStateOf(mode == "record") }
    var link by remember { mutableStateOf("") }
    fun begin() {
        pausedAt = 0L
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) {
        if (mode == "record") begin()
        requesting = false
    }
    LaunchedEffect(recording) {
        while (recording) {
            elapsed = ((if (pausedAt > 0L) pausedAt else android.os.SystemClock.elapsedRealtime()) - started) / 1000
            if (elapsed >= 1800L) stop()
            delay(250L)
        }
    }
    // Stop at background/navigation, and do not record secretly while another screen is open.
    val latestStop by rememberUpdatedState({ stop() })
    DisposableEffect(lifecycle, recorder) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) latestStop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); latestStop(); recorder.cancel() }
    }
    val videoMode = mode == "video"
    if (recording) {
        Popup(alignment = androidx.compose.ui.AbsoluteAlignment.BottomLeft) {
            Surface(Modifier.navigationBarsPadding().imePadding().padding(12.dp), shape = MaterialTheme.shapes.extraLarge, shadowElevation = 6.dp) {
                Row(Modifier.padding(horizontal = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Mic, null, tint = MaterialTheme.colorScheme.error)
                    Text((if (isAr) " ص$page · " else " p$page · ") + "${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}")
                    IconButton(onClick = {
                        val now = android.os.SystemClock.elapsedRealtime()
                        try {
                            recorder.pause(pausedAt == 0L)
                            if (pausedAt == 0L) pausedAt = now else { started += now - pausedAt; pausedAt = 0L }
                        } catch (_: IllegalStateException) { stop() }
                    }) {
                        Icon(if (pausedAt == 0L) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (pausedAt == 0L) (if (isAr) "إيقاف مؤقت" else "Pause") else (if (isAr) "متابعة" else "Resume"))
                    }
                    IconButton(onClick = { stop() }) {
                        Icon(Icons.Rounded.Stop, if (isAr) "إنهاء وحفظ" else "Finish", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    } else if (play == null && !requesting) com.example.ui.components.DockPopup(onDismiss, right = !videoMode) {
        Surface(Modifier.padding(12.dp).widthIn(max = 346.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge, shadowElevation = 8.dp) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (videoMode) (if (isAr) "فيديو" else "Video") else (if (isAr) "التسجيلات" else com.example.core.readerCopy(com.example.core.ReaderCopy.RECORDINGS)),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, if (isAr) "إغلاق" else "Close") }
                }
                if (videoMode) {
                    val valid = ReaderMediaAttachment.embedUrl(link) != null
                    var saving by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    OutlinedTextField(link, { link = it.take(2048) }, label = { Text("YouTube / Telegram") }, singleLine = true,
                        isError = link.isNotEmpty() && !valid)
                    Button(onClick = {
                        val url = link
                        saving = true
                        scope.launch {
                            try {
                                val title = ReaderMediaAttachment.fetchTitle(url)
                                    ?: if (isAr) "فيديو" else "Video"
                                val item = ReaderMediaAttachment.linkedVideo(file.subjectId, file.id, page, title, url)
                                latestAdd(item)
                                link = ""; play = item
                            } finally { saving = false }
                        }
                    }, enabled = valid && !saving, modifier = Modifier.testTag("reader_insert_video")) {
                        Text(if (saving) { if (isAr) "جارٍ تحميل الاسم…" else "Loading title…" }
                            else if (isAr) "حفظ وفتح" else "Save and open")
                    }
                } else Button(onClick = { begin() }, modifier = Modifier.testTag("reader_record_audio")) {
                    Text(if (isAr) "تسجيل" else "Record")
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                val items = annotations.filter { it.isReaderMedia && (ReaderMediaAttachment.kind(it) == ReaderMediaKind.AUDIO) != videoMode }
                if (items.isEmpty()) Text(if (isAr) "لا توجد عناصر محفوظة." else "No saved items.")
                var moreId by remember { mutableStateOf<String?>(null) }
                items.forEachIndexed { index, item ->
                    val audio = ReaderMediaAttachment.kind(item) == ReaderMediaKind.AUDIO
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { play = item }) { Icon(Icons.Rounded.PlayArrow, if (isAr) "تشغيل" else "Play") }
                        Text(item.textOverlay.ifBlank { (if (audio) { if (isAr) "تسجيل" else com.example.core.readerCopy(com.example.core.ReaderCopy.RECORDING) } else "Video") + " ${index + 1}" } + " · ${item.pageNumber}", Modifier.weight(1f))
                        IconButton(onClick = { moreId = if (moreId == item.id) null else item.id }, modifier = Modifier.testTag("reader_media_more_${item.id}")) { Icon(Icons.Rounded.MoreVert, if (isAr) "خيارات" else "Options") }
                    }
                    // Keep the actions within the same popup window as their row.
                    // A nested Android Popup can resolve its anchor against the activity window.
                    if (moreId == item.id) {
                        Column(Modifier.fillMaxWidth().padding(start = 48.dp).testTag("reader_media_menu_${item.id}"),
                            horizontalAlignment = Alignment.End) {
                                DropdownMenuItem({ Text(if (isAr) "تعديل الاسم" else "Rename") }, { moreId = null; renaming = item })
                                if (!audio && ReaderMediaAttachment.embedUrl(item.anchoredText) != null)
                                    DropdownMenuItem({ Text(if (isAr) "تغيير رابط الفيديو" else "Change video link") },
                                        { moreId = null; editingVideo = item })
                                if (audio) DropdownMenuItem({ Text(if (isAr) "مشاركة" else "Share") }, {
                                    moreId = null
                                    runCatching {
                                        val source = requireNotNull(ReaderMediaAttachment.resolve(context, item))
                                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
                                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "audio/mp4"
                                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(share, null))
                                    }.onFailure { error = if (isAr) "تعذّرت مشاركة التسجيل" else "Unable to share recording" }
                                })
                                DropdownMenuItem({ Text(if (isAr) "إزالة" else "Remove") }, { moreId = null; remove = item })
                            }
                    }
                }
            }
        }
    }
    renaming?.let { item ->
        var draft by remember(item.id) { mutableStateOf(item.textOverlay) }
        KnowraAlert(onDismissRequest = { renaming = null }, title = { Text(if (isAr) "تعديل الاسم" else "Rename") },
            text = { OutlinedTextField(draft, { draft = it.take(100) }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                onEdit(item.copy(textOverlay = draft.trim(), updatedAtMillis = System.currentTimeMillis()))
                renaming = null
            }, enabled = draft.isNotBlank()) { Text(if (isAr) "حفظ" else "Save") } })
    }
    editingVideo?.let { item ->
        var draft by remember(item.id) { mutableStateOf(item.anchoredText) }
        val valid = ReaderMediaAttachment.embedUrl(draft) != null
        KnowraAlert(onDismissRequest = { editingVideo = null },
            title = { Text(if (isAr) "تغيير رابط الفيديو" else "Change video link") },
            text = { OutlinedTextField(draft, { draft = it.take(2048) }, label = { Text("YouTube / Telegram") },
                singleLine = true, isError = draft.isNotBlank() && !valid) },
            confirmButton = { TextButton(enabled = valid, onClick = {
                onEdit(item.copy(anchoredText = draft.trim(), updatedAtMillis = System.currentTimeMillis()))
                editingVideo = null
            }) { Text(if (isAr) "حفظ" else "Save") } },
            dismissButton = { TextButton(onClick = { editingVideo = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    remove?.let { item ->
        KnowraAlert(onDismissRequest = { remove = null }, title = { Text(if (isAr) "إزالة الوسائط من الصفحة؟" else "Remove media from page?") },
            text = { Text(if (isAr) "يمكن استعادتها بالتراجع؛ تُحذف الملفات عند حذف المستند نهائيًا." else "You can undo this; the files are removed when the document is permanently deleted.") },
            confirmButton = { TextButton(onClick = { onDelete(listOf(item)); remove = null }) { Text(if (isAr) "إزالة" else "Remove") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    play?.let { item ->
        val embed = ReaderMediaAttachment.embedUrl(item.anchoredText)
        if (embed == null) MediaPlayback(item, isAr) { play = null }
        else ReaderVideoWindow(item, embed, isAr, close = { play = null })

    }
}

/** Coordinates in physical pixels, independent of reading direction. */
internal data class ReaderVideoBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun move(dx: Float, dy: Float, maxW: Float, maxH: Float) = copy(
        x = (x + dx).coerceIn(0f, (maxW - width).coerceAtLeast(0f)),
        y = (y + dy).coerceIn(0f, (maxH - height).coerceAtLeast(0f)))
    fun resize(edgeX: Int, edgeY: Int, dx: Float, dy: Float, maxW: Float, maxH: Float,
        minW: Float, minH: Float): ReaderVideoBounds {
        val left = if (edgeX < 0) (x + dx).coerceIn(0f, (x + width - minW).coerceAtLeast(0f)) else x
        val right = if (edgeX > 0) (x + width + dx).coerceIn((x + minW).coerceAtMost(maxW), maxW) else x + width
        val top = if (edgeY < 0) (y + dy).coerceIn(0f, (y + height - minH).coerceAtLeast(0f)) else y
        val bottom = if (edgeY > 0) (y + height + dy).coerceIn((y + minH).coerceAtMost(maxH), maxH) else y + height
        return ReaderVideoBounds(left, top, right - left, bottom - top)
    }
}

@Composable
private fun ReaderVideoWindow(item: PdfPageAnnotation, embed: String, isAr: Boolean, close: () -> Unit) {
    val handler = LocalUriHandler.current
    val density = LocalDensity.current
    val screen = LocalConfiguration.current
    val maxW = with(density) { (screen.screenWidthDp.dp - 16.dp).coerceAtLeast(1.dp).toPx() }
    val maxH = with(density) { (screen.screenHeightDp.dp - 40.dp).coerceAtLeast(1.dp).toPx() }
    val minW = minOf(maxW, with(density) { 240.dp.toPx() })
    val minH = minOf(maxH, with(density) { 190.dp.toPx() })
    val initialW = minOf(maxW, with(density) { 420.dp.toPx() })
    val initialH = minOf(maxH, with(density) { 300.dp.toPx() })
    var bounds by remember(item.id, maxW, maxH) {
        mutableStateOf(ReaderVideoBounds((maxW - initialW) / 2, (maxH - initialH) / 2, initialW, initialH))
    }
    var pinned by remember(item.id) { mutableStateOf(false) }
    var webView by remember { mutableStateOf<android.webkit.WebView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, webView) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) webView?.onPause()
            if (event == Lifecycle.Event.ON_START) webView?.onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun handle(edgeX: Int, edgeY: Int): Modifier = Modifier.pointerInput(pinned, maxW, maxH) {
        if (!pinned) detectDragGestures { change, drag ->
            change.consume()
            bounds = bounds.resize(edgeX, edgeY, drag.x, drag.y, maxW, maxH, minW, minH)
        }
    }
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        val margin = with(density) { 8.dp.roundToPx() }
        val position = remember(bounds.x, bounds.y, margin) {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect,
                    windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    popupContentSize: androidx.compose.ui.unit.IntSize): IntOffset =
                    IntOffset((bounds.x.toInt() + margin).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                        bounds.y.toInt().coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
            }
        }
        Popup(popupPositionProvider = position,
            properties = PopupProperties(focusable = false, dismissOnClickOutside = false)) {
            Surface(Modifier.size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() }),
                shape = MaterialTheme.shapes.large, shadowElevation = 8.dp) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(10.dp)) {
                        Row(Modifier.fillMaxWidth().pointerInput(pinned, maxW, maxH) {
                            if (!pinned) detectDragGestures { change, drag ->
                                change.consume(); bounds = bounds.move(drag.x, drag.y, maxW, maxH)
                            }
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(item.textOverlay, Modifier.weight(1f), maxLines = 1)
                            IconButton(onClick = { pinned = !pinned }, modifier = Modifier.testTag("reader_video_pin")) {
                                Icon(Icons.Rounded.PushPin, if (pinned) {
                                    if (isAr) "فك التثبيت" else "Unpin"
                                } else if (isAr) "تثبيت" else "Pin",
                                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { runCatching { handler.openUri(item.anchoredText) } }) {
                                Text(if (isAr) "خارجي" else "Open")
                            }
                            IconButton(onClick = close) { Icon(Icons.Rounded.Close, if (isAr) "إغلاق" else "Close") }
                        }
                        key(embed) {
                            AndroidView(factory = { ctx ->
                                android.webkit.WebView(ctx).apply {
                                    setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                                    setBackgroundColor(android.graphics.Color.BLACK)
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = true
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    val isYoutube = embed.startsWith("https://www.youtube-nocookie.com/")
                                    settings.setSupportMultipleWindows(isYoutube)
                                    val player = this
                                    val base = "https://${ctx.packageName}/"
                                    fun showYoutube(target: String, autoplay: Boolean) {
                                        val src = target + "?controls=1&amp;playsinline=1&amp;autoplay=" +
                                            (if (autoplay) "1" else "0") + "&amp;origin=" +
                                            android.net.Uri.encode(base.trimEnd('/'))
                                        val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin"></head><body style="margin:0;background:#000"><iframe title="Video" src="$src" style="position:fixed;inset:0;width:100%;height:100%;border:0" allow="autoplay; encrypted-media; picture-in-picture" referrerpolicy="strict-origin-when-cross-origin"></iframe></body></html>"""
                                        player.loadDataWithBaseURL(base, html, "text/html", "UTF-8", null)
                                    }
                                    fun openRecommendation(url: String): Boolean {
                                        val target = ReaderMediaAttachment.recommendedVideoEmbed(url) ?: return false
                                        player.post { if (webView === player) showYoutube(target, autoplay = true) }
                                        return true
                                    }
                                    webViewClient = object : android.webkit.WebViewClient() {
                                        override fun shouldOverrideUrlLoading(view: android.webkit.WebView,
                                            request: android.webkit.WebResourceRequest): Boolean {
                                            if (isYoutube && (request.isForMainFrame || request.hasGesture()) &&
                                                openRecommendation(request.url.toString())) return true
                                            // Never turn the embedded player into a general-purpose browser.
                                            return request.isForMainFrame
                                        }
                                    }
                                    webChromeClient = object : android.webkit.WebChromeClient() {
                                        override fun onCreateWindow(view: android.webkit.WebView, isDialog: Boolean,
                                            isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                                            if (!isYoutube || !isUserGesture) return false
                                            // YouTube recommendations can use target=_blank. Capture their destination
                                            // into the same player rather than silently blocking a new tab.
                                            val child = android.webkit.WebView(ctx)
                                            child.settings.allowFileAccess = false
                                            child.settings.allowContentAccess = false
                                            child.settings.javaScriptEnabled = false
                                            var closed = false
                                            fun closeChild() {
                                                if (closed) return
                                                closed = true
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { child.stopLoading(); child.destroy() }
                                            }
                                            child.webViewClient = object : android.webkit.WebViewClient() {
                                                override fun shouldOverrideUrlLoading(view: android.webkit.WebView,
                                                    request: android.webkit.WebResourceRequest): Boolean {
                                                    if (!request.isForMainFrame) return true
                                                    openRecommendation(request.url.toString())
                                                    closeChild()
                                                    return true
                                                }
                                                override fun onPageStarted(view: android.webkit.WebView, url: String, favicon: android.graphics.Bitmap?) {
                                                    if (url == "about:blank") return
                                                    openRecommendation(url)
                                                    closeChild()
                                                }
                                            }
                                            val transport = resultMsg.obj as? android.webkit.WebView.WebViewTransport
                                            if (transport == null) { closeChild(); return false }
                                            transport.webView = child
                                            resultMsg.sendToTarget()
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ closeChild() }, 5000L)
                                            return true
                                        }
                                    }
                                    if (isYoutube) showYoutube(embed, autoplay = false) else loadUrl(embed)
                                    webView = this
                                }
                            }, modifier = Modifier.fillMaxWidth().weight(1f),
                                onRelease = { it.stopLoading(); it.destroy(); if (webView === it) webView = null })
                        }
                    }
                    if (!pinned) {
                        // Leave the video itself fully interactive. Edges and corners are independent hit targets.
                        Box(Modifier.align(Alignment.CenterStart).width(10.dp).fillMaxHeight().then(handle(-1, 0)).testTag("reader_video_resize_left"))
                        Box(Modifier.align(Alignment.CenterEnd).width(10.dp).fillMaxHeight().then(handle(1, 0)).testTag("reader_video_resize_right"))
                        Box(Modifier.align(Alignment.TopCenter).height(10.dp).fillMaxWidth().then(handle(0, -1)).testTag("reader_video_resize_top"))
                        Box(Modifier.align(Alignment.BottomCenter).height(10.dp).fillMaxWidth().then(handle(0, 1)).testTag("reader_video_resize_bottom"))
                        for ((alignment, edges) in listOf(Alignment.TopStart to (-1 to -1),
                            Alignment.TopEnd to (1 to -1), Alignment.BottomStart to (-1 to 1), Alignment.BottomEnd to (1 to 1))) {
                            Box(Modifier.align(alignment).size(18.dp).then(handle(edges.first, edges.second)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPlayback(item: PdfPageAnnotation, isAr: Boolean, dismiss: () -> Unit) {
    val context = LocalContext.current
    val file = remember(item) { ReaderMediaAttachment.resolve(context, item) }
    val audio = ReaderMediaAttachment.kind(item) == ReaderMediaKind.AUDIO
    var error by remember { mutableStateOf(file == null) }
    var playing by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf(false) }
    var position by remember(item) { mutableFloatStateOf(0f) }
    var duration by remember(item) { mutableFloatStateOf(1f) }
    var volume by remember(item) { mutableFloatStateOf(1f) }
    var speed by remember(item) { mutableFloatStateOf(1f) }
    fun time(value: Float): String {
        val seconds = value.toInt().coerceAtLeast(0) / 1000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
    val player = remember(item, audio) { if (audio && file != null) MediaPlayer() else null }
    var video by remember { mutableStateOf<VideoView?>(null) }
    DisposableEffect(player, file) {
        if (player != null && file != null) {
            try {
                player.setDataSource(file.absolutePath)
                player.setOnPreparedListener { duration = it.duration.toFloat().coerceAtLeast(1f); prepared = true }
                player.setOnCompletionListener { playing = false }
                player.setOnErrorListener { _, _, _ -> error = true; playing = false; true }
                player.prepareAsync()
            } catch (_: Exception) { error = true }
        }
        onDispose { player?.release() }
    }
    DisposableEffect(Unit) { onDispose { video?.stopPlayback() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                runCatching { if (prepared && player?.isPlaying == true) player.pause() }
                runCatching { video?.pause() }
                playing = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, playing, prepared) {
        while (playing && prepared) {
            position = runCatching { player?.currentPosition?.toFloat() ?: 0f }.getOrDefault(0f)
            delay(200)
        }
    }
    com.example.ui.components.DockPanel(onDismissRequest = dismiss, title = { Text(if (isAr) "تشغيل الوسائط" else "Play media") },
        text = {
            when {
                error -> Text(if (isAr) "الملف غير متاح أو لا يدعم الجهاز تشغيله." else "The file is missing or the device cannot play it.")
                audio -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(position.coerceIn(0f, duration), { next ->
                        position = next
                        if (prepared) runCatching { player?.seekTo(next.toInt()) }
                    }, enabled = prepared, valueRange = 0f..duration)
                    Text("${time(position)} / ${time(duration)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        TextButton(enabled = prepared, onClick = {
                            position = (position - 10000f).coerceAtLeast(0f); runCatching { player?.seekTo(position.toInt()) }
                        }) { Text("−10s") }
                        Button(enabled = prepared, onClick = {
                            if (player != null && prepared) runCatching {
                                if (playing) player.pause() else { player.start(); player.playbackParams = player.playbackParams.setSpeed(speed) }
                                playing = !playing
                            }.onFailure { error = true }
                        }) { Text(if (playing) { if (isAr) "إيقاف مؤقت" else "Pause" } else { if (isAr) "تشغيل" else "Play" }) }
                        TextButton(enabled = prepared, onClick = {
                            position = (position + 10000f).coerceAtMost(duration); runCatching { player?.seekTo(position.toInt()) }
                        }) { Text("+10s") }
                    }
                    Text(if (isAr) "الصوت" else "Volume")
                    Slider(volume, { volume = it; runCatching { player?.setVolume(it, it) } }, enabled = prepared)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                            FilterChip(speed == value, {
                                speed = value
                                if (playing) runCatching { player?.let { it.playbackParams = it.playbackParams.setSpeed(value) } }
                            }, { Text("${value}×") })
                        }
                    }
                }
                file != null -> AndroidView(factory = { ctx ->
                    VideoView(ctx).apply {
                        val controls = MediaController(ctx); controls.setAnchorView(this); setMediaController(controls)
                        setOnErrorListener { _, _, _ -> error = true; true }
                        setVideoURI(Uri.fromFile(file))
                        setOnPreparedListener { controls.show(0) }
                        video = this
                    }
                }, modifier = Modifier.fillMaxWidth().height(260.dp))
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text(if (isAr) "إغلاق" else "Close") } })
}
