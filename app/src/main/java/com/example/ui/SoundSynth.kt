package com.example.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sin

object SoundSynth {
    enum class SoundEffect(val displayName: String) {
        NONE("None"),
        SUBTLE_CHIRP("Subtle Chirp"),
        GENTLE_CHIME("Gentle Chime"),
        COSMIC_PING("Cosmic Ping"),
        TRIUMPH("Triumph Fanfare")
    }

    suspend fun playCompletionSound(effect: SoundEffect) = withContext(Dispatchers.Default) {
        when (effect) {
            SoundEffect.NONE -> {}
            SoundEffect.SUBTLE_CHIRP -> playTone(listOf(880f to 0.05f, 1320f to 0.08f))
            SoundEffect.GENTLE_CHIME -> playTone(listOf(523.25f to 0.12f, 659.25f to 0.12f, 783.99f to 0.15f))
            SoundEffect.COSMIC_PING -> playTone(listOf(1046.50f to 0.04f, 2093.00f to 0.08f), fadeOut = true)
            SoundEffect.TRIUMPH -> playTone(listOf(523.25f to 0.1f, 523.25f to 0.1f, 659.25f to 0.1f, 783.99f to 0.15f, 1046.50f to 0.25f))
        }
    }

    suspend fun playReminderSound(effect: SoundEffect) = withContext(Dispatchers.Default) {
        when (effect) {
            SoundEffect.NONE -> {}
            SoundEffect.SUBTLE_CHIRP -> playTone(listOf(600f to 0.1f, 600f to 0.1f))
            SoundEffect.GENTLE_CHIME -> playTone(listOf(440.00f to 0.15f, 554.37f to 0.25f))
            SoundEffect.COSMIC_PING -> playTone(listOf(880.00f to 0.05f, 1760.00f to 0.05f))
            SoundEffect.TRIUMPH -> playTone(listOf(440f to 0.1f, 554f to 0.1f, 659f to 0.2f))
        }
    }

    private fun playTone(notes: List<Pair<Float, Float>>, fadeOut: Boolean = false) {
        val sampleRate = 44100
        var totalSamples = 0
        for (note in notes) {
            totalSamples += (note.second * sampleRate).toInt()
        }
        if (totalSamples <= 0) return
        val buffer = ShortArray(totalSamples)
        var currentSample = 0
        for (note in notes) {
            val freq = note.first
            val durationSec = note.second
            val samplesCount = (durationSec * sampleRate).toInt()
            for (i in 0 until samplesCount) {
                val t = i.toDouble() / sampleRate
                val angle = 2.0 * Math.PI * freq * t
                var amplitude = 32767.0 * 0.35 // Comfortable, pleasant volume
                
                // apply volume envelope to avoid clicking
                if (fadeOut) {
                    val progress = i.toDouble() / samplesCount
                    amplitude *= (1.0 - progress)
                } else {
                    if (i > samplesCount * 0.8) {
                        val progress = (i - samplesCount * 0.8) / (samplesCount * 0.2)
                        amplitude *= (1.0 - progress)
                    }
                }

                if (currentSample < totalSamples) {
                    buffer[currentSample++] = (sin(angle) * amplitude).toInt().toShort()
                }
            }
        }

        try {
            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(totalSamples * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            audioTrack.write(buffer, 0, totalSamples)
            audioTrack.play()
            
            val playTimeMs = (notes.sumOf { it.second.toDouble() } * 1000).toLong() + 100
            Thread.sleep(playTimeMs)
            audioTrack.stop()
            audioTrack.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
