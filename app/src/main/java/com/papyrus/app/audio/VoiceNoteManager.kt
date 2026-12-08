package com.papyrus.app.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Records mono AAC in .m4a at ~32 kbps with a 2-minute / 500 KB limit.
 * Supports pause, resume, preview playback, re-record, and delete.
 */
class VoiceNoteManager(private val context: Context) {

    companion object {
        const val MAX_DURATION_MS = 120_000L
        const val MAX_BYTES = 500 * 1024L
        const val BIT_RATE = 32_000
        const val SAMPLE_RATE = 22_050
    }

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeOutputFile: File? = null
    private var startedAtMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var isPaused: Boolean = false

    fun startRecording(outputFile: File) {
        stopRecording()
        stopPlayback()
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(SAMPLE_RATE)
            setAudioEncodingBitRate(BIT_RATE)
            setMaxDuration(MAX_DURATION_MS.toInt())
            setMaxFileSize(MAX_BYTES)
            setOutputFile(outputFile.absolutePath)
            prepare()
            start()
        }
        recorder = rec
        activeOutputFile = outputFile
        startedAtMs = System.currentTimeMillis()
        accumulatedMs = 0L
        isPaused = false
    }

    fun pauseRecording() {
        val rec = recorder ?: return
        if (!isPaused) {
            rec.pause()
            accumulatedMs += (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            isPaused = true
        }
    }

    fun resumeRecording() {
        val rec = recorder ?: return
        if (isPaused) {
            rec.resume()
            startedAtMs = System.currentTimeMillis()
            isPaused = false
        }
    }

    fun stopRecording(): RecordedVoiceResult? {
        val rec = recorder ?: return null
        val file = activeOutputFile
        if (!isPaused) {
            accumulatedMs += (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        }
        runCatching { rec.stop() }
        runCatching { rec.release() }
        recorder = null
        activeOutputFile = null
        isPaused = false

        val duration = accumulatedMs.coerceAtMost(MAX_DURATION_MS)
        return if (file != null && file.exists() && file.length() > 0) {
            RecordedVoiceResult(file = file, durationMs = duration, sizeBytes = file.length())
        } else {
            null
        }
    }

    fun currentElapsedMs(): Long {
        if (recorder == null) return 0L
        return if (isPaused) accumulatedMs else accumulatedMs + (System.currentTimeMillis() - startedAtMs)
    }

    fun playFile(file: File, onComplete: () -> Unit = {}) {
        stopPlayback()
        if (!file.exists()) return
        val mp = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            prepare()
            setOnCompletionListener {
                onComplete()
            }
            start()
        }
        player = mp
    }

    fun stopPlayback() {
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }
}

data class RecordedVoiceResult(
    val file: File,
    val durationMs: Long,
    val sizeBytes: Long
)
