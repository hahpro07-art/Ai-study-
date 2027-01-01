package com.example.ui.components.pdf

import android.Manifest
import androidx.compose.foundation.gestures.detectDragGestures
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
    remove?.let { item ->
        KnowraAlert(onDismissRequest = { remove = null }, title = { Text(if (isAr) "إزالة الوسائط من الصفحة؟" else "Remove media from page?") },
            text = { Text(if (isAr) "يمكن استعادتها بالتراجع؛ تُحذف الملفات عند حذف المستند نهائيًا." else "You can undo this; the files are removed when the document is permanently deleted.") },
            confirmButton = { TextButton(onClick = { onDelete(listOf(item)); remove = null }) { Text(if (isAr) "إزالة" else "Remove") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    play?.let { item ->
        val embed = ReaderMediaAttachment.embedUrl(item.anchoredText)
        if (embed == null) MediaPlayback(item, isAr) { play = null }
        else {
            val handler = LocalUriHandler.current
            var delta by remember { mutableStateOf(Offset.Zero) }
            var scale by remember { mutableFloatStateOf(1f) }
            val screen = LocalConfiguration.current
            val density = androidx.compose.ui.platform.LocalDensity.current
            val panelWidth = (370 * scale).dp.coerceAtMost((screen.screenWidthDp - 16).dp)
            val panelHeight = (214 * scale).dp.coerceAtMost((screen.screenHeightDp - 100).dp.coerceAtLeast(120.dp))
            val limitX = with(density) { ((screen.screenWidthDp.dp - panelWidth) / 2).toPx().coerceAtLeast(0f) }
            val limitY = with(density) { ((screen.screenHeightDp.dp - panelHeight - 64.dp) / 2).toPx().coerceAtLeast(0f) }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            Popup(alignment = Alignment.Center, offset = IntOffset(delta.x.coerceIn(-limitX, limitX).toInt(), delta.y.coerceIn(-limitY, limitY).toInt())) {
                Surface(Modifier.width(panelWidth), shape = MaterialTheme.shapes.large, shadowElevation = 8.dp) {
                    Column {
                        Row(Modifier.padding(start = 12.dp).pointerInput(limitX, limitY) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                delta = Offset((delta.x + drag.x).coerceIn(-limitX, limitX), (delta.y + drag.y).coerceIn(-limitY, limitY))
                            }
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(item.textOverlay, Modifier.weight(1f), maxLines = 1)
                            TextButton(onClick = { runCatching { handler.openUri(item.anchoredText) } }) { Text(if (isAr) "خارجي" else "Open") }
                            TextButton(onClick = { scale = (scale - .25f).coerceAtLeast(.65f) }) { Text("−") }
                            TextButton(onClick = { scale = (scale + .25f).coerceAtMost(2f) }) { Text("+") }
                            IconButton(onClick = { play = null }) { Icon(Icons.Rounded.Close, if (isAr) "إغلاق" else "Close") }
                        }
                        AndroidView(factory = { ctx ->
                            android.webkit.WebView(ctx).apply {
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                webChromeClient = android.webkit.WebChromeClient()
                                webViewClient = object : android.webkit.WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest) = request.isForMainFrame
                                }
                                // YouTube needs a referrer identifying the embedding application.
                                if (embed.startsWith("https://www.youtube-nocookie.com/")) {
                                    loadUrl(embed + "?controls=1&playsinline=1", mapOf("Referer" to "https://${ctx.packageName}/"))
                                } else loadUrl(embed)
                            }
                        }, modifier = Modifier.fillMaxWidth().height(panelHeight),
                            onRelease = { it.stopLoading(); it.destroy() })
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
