package dev.kent.windbook.learning.speaking

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import java.io.File
import java.util.UUID

/** Keeps the first recording and the most recent successful retry. */
internal class SpeakingTakes(private val directory: File) {
    private var pending: File? = null
    val saved = mutableListOf<File>()

    fun begin(): File {
        check(pending == null)
        directory.mkdirs()
        return File.createTempFile("take-", ".m4a", directory).also { pending = it }
    }

    fun finish(success: Boolean) {
        val file = pending ?: return
        pending = null
        if (success) {
            if (saved.size == 2) saved.removeAt(1).delete()
            saved.add(file)
        } else file.delete()
    }

    fun clear() {
        finish(false)
        saved.clear()
        directory.deleteRecursively()
    }
}

internal class SpeakingAudio(private val context: Context) {
    private val takes = SpeakingTakes(File(processFolder(context), UUID.randomUUID().toString()))
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    val count get() = takes.saved.size

    fun start(): Boolean {
        stopPlayback()
        return try {
            val file = takes.begin()
            recorder = MediaRecorder(context)
            requireNotNull(recorder).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file)
                prepare()
                start()
            }
            true
        } catch (_: Exception) {
            stop(false)
            false
        }
    }

    fun stop(keep: Boolean): Boolean {
        val current = recorder
        recorder = null
        val completed = current != null && runCatching { current.stop() }.isSuccess
        runCatching { current?.release() }
        takes.finish(keep && completed)
        return completed
    }

    fun stopPlayback() {
        player?.release()
        player = null
    }

    fun play(index: Int): Boolean {
        stopPlayback()
        val file = takes.saved.getOrNull(index) ?: return false
        return try {
            player = MediaPlayer()
            requireNotNull(player).apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { if (it === player) stopPlayback() }
                setOnErrorListener { whom, _, _ -> if (whom === player) stopPlayback(); true }
                prepare()
                start()
            }
            true
        } catch (_: Exception) {
            stopPlayback()
            false
        }
    }

    fun clear() {
        stop(false)
        stopPlayback()
        takes.clear()
    }

    companion object {
        private var folder: File? = null

        @Synchronized internal fun processFolder(context: Context): File {
            folder?.let { return it }
            return File(context.cacheDir, "speaking").also {
                it.deleteRecursively()
                it.mkdirs()
                folder = it
            }
        }
    }
}
