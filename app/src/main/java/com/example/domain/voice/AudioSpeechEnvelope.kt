package com.example.domain.voice

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Articulation mouth shapes (visemes) used for synchronized professor lip-sync animation.
 */
enum class MouthViseme {
    CLOSED,      // Silence, bilabials (m, b, p, م, ب)
    SMALL_ROUND, // Soft consonants / short vowels
    WIDE_EE,     // Front vowels (i, e, ي, ى)
    OPEN_AH,     // Open vowels (a, ا, أ, آ, ع, ح)
    ROUND_OO     // Rounded vowels (o, u, و)
}

/**
 * Lightweight, zero-allocation-friendly real audio envelope & viseme extractor.
 *  - For Cloud Gemini 3.8 TTS WAV / PCM payloads: reads actual 16-bit PCM sample amplitudes
 *    into 50ms RMS buckets (~20 Hz) so mouth movement and waveform bars match the real voice!
 *  - For Local Android TTS (and viseme refinement): maps the currently spoken Arabic/English
 *    character at the live utterance cursor to realistic mouth visemes.
 */
object AudioSpeechEnvelope {

    /**
     * Extracts a normalized 0f..1f RMS amplitude envelope from a WAV (`RIFF....WAVE`)
     * or raw 16-bit little-endian mono PCM byte array, sampled into fixed bucket windows.
     */
    fun extractEnvelope(
        bytes: ByteArray,
        defaultSampleRateHz: Int = 24_000,
        bucketDurationMs: Int = 50
    ): FloatArray {
        if (bytes.size < 4) return floatArrayOf()

        var dataOffset = 0
        var dataLength = bytes.size
        var sampleRate = defaultSampleRateHz
        var numChannels = 1
        var bitsPerSample = 16

        // Parse standard RIFF/WAVE header if present so we read ONLY the actual PCM `data` chunk
        if (AudioPayloadClassifier.hasWavHeader(bytes) && bytes.size >= 44) {
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = readInt32LE(bytes, pos + 4).coerceAtLeast(0)
                val chunkBodyStart = pos + 8
                if (chunkId == "fmt " && chunkSize >= 16 && chunkBodyStart + 16 <= bytes.size) {
                    numChannels = readInt16LE(bytes, chunkBodyStart + 2).coerceIn(1, 2)
                    sampleRate = readInt32LE(bytes, chunkBodyStart + 4).coerceIn(8_000, 96_000)
                    bitsPerSample = readInt16LE(bytes, chunkBodyStart + 14).coerceIn(8, 32)
                } else if (chunkId == "data") {
                    dataOffset = chunkBodyStart
                    dataLength = min(chunkSize, bytes.size - chunkBodyStart).coerceAtLeast(0)
                    break
                }
                val advance = 8 + chunkSize + (chunkSize and 1)
                if (advance <= 0) break
                pos += advance
            }
        }

        if (bitsPerSample != 16 || dataLength < 2) {
            return FloatArray(1) { 0.45f }
        }

        val bytesPerFrame = 2 * numChannels
        val totalFrames = dataLength / bytesPerFrame
        if (totalFrames <= 0) return FloatArray(1) { 0.45f }

        val framesPerBucket = ((sampleRate * bucketDurationMs) / 1000).coerceAtLeast(1)
        val bucketCount = ((totalFrames + framesPerBucket - 1) / framesPerBucket).coerceIn(1, 2400)
        val rawRms = FloatArray(bucketCount)
        var maxRms = 0.001f

        for (b in 0 until bucketCount) {
            val startFrame = b * framesPerBucket
            val endFrame = min(startFrame + framesPerBucket, totalFrames)
            var sumSq = 0.0
            var count = 0
            // Subsample every 4th frame for ultra-fast <1ms extraction on low-end Android CPUs
            var f = startFrame
            while (f < endFrame) {
                val byteIdx = dataOffset + f * bytesPerFrame
                if (byteIdx + 1 < bytes.size) {
                    val sample = readSignedInt16LE(bytes, byteIdx) / 32768.0
                    sumSq += sample * sample
                    count++
                }
                f += 4
            }
            val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
            rawRms[b] = rms
            if (rms > maxRms) maxRms = rms
        }

        // Normalize gently against the clip peak with a noise-floor gate so pauses close the mouth cleanly
        val normScale = maxRms.coerceAtLeast(0.08f)
        val normalized = FloatArray(bucketCount)
        for (i in 0 until bucketCount) {
            val v = (rawRms[i] / normScale).coerceIn(0f, 1f)
            normalized[i] = if (v < 0.08f) 0f else v
        }
        return normalized
    }

    /**
     * Samples the precomputed RMS envelope at a normalized 0f..1f playback progress position.
     */
    fun sampleEnvelopeAtProgress(envelope: FloatArray, progress: Float): Float {
        if (envelope.isEmpty()) return 0f
        val idx = (progress.coerceIn(0f, 0.9999f) * envelope.size).toInt().coerceIn(0, envelope.lastIndex)
        return envelope[idx]
    }

    /**
     * Maps the active character inside an Arabic or English spoken utterance to a realistic viseme.
     */
    fun estimateVisemeForTextPosition(text: String, progress: Float, amplitude: Float): MouthViseme {
        if (amplitude < 0.08f || text.isBlank()) return MouthViseme.CLOSED
        val idx = (progress.coerceIn(0f, 0.9999f) * text.length).toInt().coerceIn(0, text.lastIndex)
        val ch = text[idx].lowercaseChar()
        return when (ch) {
            ' ', ',', '.', '،', '؛', '؟', '!', ':', '-', '\n' -> MouthViseme.CLOSED
            'm', 'b', 'p', 'م', 'ب' -> if (amplitude > 0.55f) MouthViseme.SMALL_ROUND else MouthViseme.CLOSED
            'a', 'ا', 'أ', 'إ', 'آ', 'ع', 'ح', 'ه', 'ة', 'َ' -> MouthViseme.OPEN_AH
            'o', 'u', 'w', 'و', 'ؤ', 'ُ' -> MouthViseme.ROUND_OO
            'e', 'i', 'y', 'ي', 'ى', 'ئ', 'ِ' -> MouthViseme.WIDE_EE
            else -> when {
                amplitude >= 0.65f -> MouthViseme.OPEN_AH
                amplitude >= 0.35f -> MouthViseme.WIDE_EE
                else -> MouthViseme.SMALL_ROUND
            }
        }
    }

    /**
     * Estimates a smooth speech amplitude for local Android TTS based on character density
     * and punctuation pauses around the active utterance cursor.
     */
    fun estimateLocalSpeechAmplitude(text: String, progress: Float): Float {
        if (text.isBlank()) return 0f
        val idx = (progress.coerceIn(0f, 0.9999f) * text.length).toInt().coerceIn(0, text.lastIndex)
        val ch = text[idx].lowercaseChar()
        return when (ch) {
            '.', '،', '؛', '؟', '!', ':', '\n' -> 0.05f
            ' ' -> 0.16f
            'a', 'e', 'i', 'o', 'u', 'ا', 'أ', 'آ', 'و', 'ي', 'ع' -> 0.86f
            'm', 'b', 'p', 'م', 'ب' -> 0.25f
            else -> 0.52f + 0.18f * abs(kotlin.math.sin(idx * 1.7)).toFloat()
        }
    }

    private fun readInt16LE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun readSignedInt16LE(b: ByteArray, offset: Int): Int {
        val lo = b[offset].toInt() and 0xFF
        val hi = b[offset + 1].toInt() // signed high byte
        return (hi shl 8) or lo
    }

    private fun readInt32LE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or
            ((b[offset + 3].toInt() and 0xFF) shl 24)
    }
}
