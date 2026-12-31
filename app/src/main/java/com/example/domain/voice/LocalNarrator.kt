package com.example.domain.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import kotlinx.coroutines.*
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class LocalNarrator(context: Context) {
    companion object {
        const val LICENSE = "https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE"
        private const val MODEL = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
        private val names = listOf("duration_predictor.int8.onnx","text_encoder.int8.onnx",
            "vector_estimator.int8.onnx","vocoder.int8.onnx","tts.json","unicode_indexer.bin","voice.bin")
        private val installLock = kotlinx.coroutines.sync.Mutex()
    }
    private val prefs = context.applicationContext.getSharedPreferences("localNarration", 0)
    private val folder = File(context.noBackupFilesDir, MODEL)
    val installed get() = folder.isDirectory && names.all { File(folder,it).length() > 0 }
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false) && installed
        set(value) { prefs.edit().putBoolean("enabled",value).apply() }
    var speaker: Int
        get() = prefs.getInt("speaker",0).coerceIn(0,9)
        set(value) { prefs.edit().putInt("speaker",value.coerceIn(0,9)).apply() }

    suspend fun install() = withContext(Dispatchers.IO) {
        installLock.lock()
        try {
            if (!installed) {
                val staging = File(folder.parentFile, MODEL + ".part")
                staging.deleteRecursively()
                check(staging.mkdirs())
                try {
                    val connection = URL("https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$MODEL.tar.bz2").openConnection()
                    connection.connectTimeout = 20000
                    connection.readTimeout = 45000
                    val found = mutableSetOf<String>()
                    connection.getInputStream().buffered().use { raw ->
                        TarArchiveInputStream(BZip2CompressorInputStream(raw)).use { tar ->
                            var total = 0L
                            val buffer = ByteArray(65536)
                            while (true) {
                                ensureActive()
                                val entry = tar.nextTarEntry ?: break
                                total += entry.size
                                require(entry.size in 0L..250000000L && total in 0L..400000000L)
                                val name = entry.name.substringAfterLast('/')
                                if (name !in names) continue
                                require(entry.isFile && !entry.isLink && !entry.isSymbolicLink && found.add(name))
                                val file = File(staging,name)
                                file.outputStream().use { output ->
                                    while (true) {
                                        ensureActive()
                                        val count = tar.read(buffer)
                                        if (count < 0) break
                                        output.write(buffer,0,count)
                                    }
                                }
                                check(file.length() == entry.size && entry.size > 0)
                            }
                        }
                    }
                    check(found.size == names.size)
                    if (folder.exists()) check(folder.deleteRecursively())
                    check(staging.renameTo(folder))
                } finally { staging.deleteRecursively() }
            }
            enabled = true
        } finally { installLock.unlock() }
    }

    private var engine: OfflineTts? = null
    private val cache = object : android.util.LruCache<String,CloudAudioPayload>(8*1024*1024) {
        override fun sizeOf(key:String,value:CloudAudioPayload) = value.bytes.size
    }
    @Synchronized fun render(text:String, lang:String): CloudAudioPayload {
        val id = speaker
        val key = "$id:$lang:$text"
        cache.get(key)?.let { return it }
        val files = names.map { File(folder,it).absolutePath }
        val model = engine ?: OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
            numThreads = 2, supertonic = OfflineTtsSupertonicModelConfig(
                durationPredictor = files[0], textEncoder = files[1], vectorEstimator = files[2],
                vocoder = files[3], ttsJson = files[4], unicodeIndexer = files[5], voiceStyle = files[6]
            )))).also { engine = it }
        val audio = model.generateWithConfig(text, GenerationConfig(sid=id, numSteps=5, extra=mapOf("lang" to lang)))
        check(audio.samples.isNotEmpty() && audio.sampleRate in 8000..48000)
        var peak = 1f
        for (v in audio.samples) peak = maxOf(peak, kotlin.math.abs(v))
        val pcm = ByteBuffer.allocate(audio.samples.size*2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in audio.samples) pcm.putShort((v * 32000f / peak).toInt().toShort())
        return CloudAudioPayload(pcm.array(),"audio/L16;codec=pcm;rate="+audio.sampleRate,"Supertonic 3","offline")
            .also { cache.put(key,it) }
    }
    @Synchronized fun close() { engine?.release(); engine = null; cache.evictAll() }
}
