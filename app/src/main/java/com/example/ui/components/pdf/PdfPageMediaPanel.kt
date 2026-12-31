package com.example.ui.components.pdf

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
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
import kotlinx.coroutines.launch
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
    file: PdfFileEntity, page: Int, annotations: List<PdfPageAnnotation>, isAr: Boolean,
    onAdd: (PdfPageAnnotation) -> Unit, onDelete: (List<PdfPageAnnotation>) -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val recorder = remember(file.id, page) { PageRecorder() }
    var recording by remember { mutableStateOf(false) }
    var started by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var play by remember { mutableStateOf<PdfPageAnnotation?>(null) }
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            loading = true; error = ""
            try {
                attach(ReaderMediaAttachment.importVideo(context, file.id, uri))
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { error = if (isAr) "تعذّر إضافة الفيديو. الحد الأقصى 100 ميغابايت." else "Could not add video. Maximum size is 100 MB." }
            finally { loading = false }
        }
    }
    LaunchedEffect(recording) {
        while (recording) {
            elapsed = (android.os.SystemClock.elapsedRealtime() - started) / 1000
            if (elapsed >= 1800L) stop()
            delay(250L)
        }
    }
    // Stop at background/navigation, and do not record secretly while another screen is open.
    val latestStop by rememberUpdatedState({ stop() })
    DisposableEffect(lifecycle, recorder) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) latestStop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); recorder.cancel() }
    }
    KnowraAlert(
        onDismissRequest = { if (!loading) { stop(); onDismiss() } },
        title = { Text(if (isAr) "وسائط الصفحة $page" else "Page $page media") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (recording) stop()
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }, enabled = !loading, modifier = Modifier.weight(1f).testTag("reader_record_audio")) {
                        Icon(Icons.Rounded.Mic, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp))
                        Text(if (recording) { if (isAr) "إيقاف" else "Stop" } else { if (isAr) "تسجيل" else "Record" })
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("video/*")) }, enabled = !recording && !loading,
                        modifier = Modifier.weight(1f).testTag("reader_insert_video")) {
                        Icon(Icons.Rounded.Videocam, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp))
                        Text(if (isAr) "فيديو" else "Video")
                    }
                }
                if (recording) Text("${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}", color = MaterialTheme.colorScheme.error)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                val items = annotations.filter { it.pageNumber == page && it.isReaderMedia }
                if (items.isEmpty() && !recording) Text(if (isAr) "لا توجد تسجيلات أو فيديوهات لهذه الصفحة." else "No recordings or videos on this page.")
                items.forEachIndexed { index, item ->
                    val audio = ReaderMediaAttachment.kind(item) == ReaderMediaKind.AUDIO
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (!recording && !loading) play = item }, enabled = !recording && !loading) { Icon(Icons.Rounded.PlayArrow, if (isAr) "تشغيل" else "Play") }
                        Text((if (audio) { if (isAr) "تسجيل صوتي" else "Audio recording" } else { if (isAr) "فيديو" else "Video" }) + " ${index + 1}", Modifier.weight(1f))
                        IconButton(onClick = { remove = item }, enabled = !recording && !loading) { Icon(Icons.Rounded.Delete, if (isAr) "إزالة" else "Remove") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { stop(); onDismiss() }, enabled = !loading) { Text(if (isAr) "تم" else "Done") } }
    )
    remove?.let { item ->
        KnowraAlert(onDismissRequest = { remove = null }, title = { Text(if (isAr) "إزالة الوسائط من الصفحة؟" else "Remove media from page?") },
            text = { Text(if (isAr) "يمكن استعادتها بالتراجع؛ تُحذف الملفات عند حذف المستند نهائيًا." else "You can undo this; the files are removed when the document is permanently deleted.") },
            confirmButton = { TextButton(onClick = { onDelete(listOf(item)); remove = null }) { Text(if (isAr) "إزالة" else "Remove") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    play?.let { item -> MediaPlayback(item, isAr) { play = null } }
}

@Composable
private fun MediaPlayback(item: PdfPageAnnotation, isAr: Boolean, dismiss: () -> Unit) {
    val context = LocalContext.current
    val file = remember(item) { ReaderMediaAttachment.resolve(context, item) }
    val audio = ReaderMediaAttachment.kind(item) == ReaderMediaKind.AUDIO
    var error by remember { mutableStateOf(file == null) }
    var playing by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf(false) }
    val player = remember(item, audio) { if (audio && file != null) MediaPlayer() else null }
    var video by remember { mutableStateOf<VideoView?>(null) }
    DisposableEffect(player, file) {
        if (player != null && file != null) {
            try {
                player.setDataSource(file.absolutePath)
                player.setOnPreparedListener { prepared = true }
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
    KnowraAlert(onDismissRequest = dismiss, title = { Text(if (isAr) "تشغيل الوسائط" else "Play media") },
        text = {
            when {
                error -> Text(if (isAr) "الملف غير متاح أو لا يدعم الجهاز تشغيله." else "The file is missing or the device cannot play it.")
                audio -> Button(onClick = {
                    if (player != null && prepared) {
                        if (playing) player.pause() else player.start()
                        playing = !playing
                    }
                }, enabled = prepared) { Text(if (playing) { if (isAr) "إيقاف مؤقت" else "Pause" } else { if (isAr) "تشغيل" else "Play" }) }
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
