package com.example.mistymountains

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizes realistic low-frequency rolling thunder rumble on a background thread
 * with zero external audio asset dependencies.
 */
object ThunderSoundPlayer {

    @Volatile
    private var isPlaying = false

    fun playThunder(intensity: Float = 1.0f) {
        if (isPlaying) return
        isPlaying = true

        thread(start = true) {
            var track: AudioTrack? = null
            try {
                val sampleRate = 22050
                val durationSec = 2.8
                val numSamples = (sampleRate * durationSec).toInt()
                val buffer = ShortArray(numSamples)

                var lowPass1 = 0.0
                var lowPass2 = 0.0
                var subPhase = 0.0
                val subFreq = 42.0 + Random.nextDouble(-6.0, 8.0)
                val secondCrackSample = (sampleRate * Random.nextDouble(0.35, 0.75)).toInt()

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    // Initial clap envelope + secondary distant echo crack + long rolling decay
                    val primaryEnv = if (t < 0.06) (t / 0.06) else exp(-(t - 0.06) * 1.55)
                    val echoEnv = if (i > secondCrackSample) {
                        val te = (i - secondCrackSample).toDouble() / sampleRate
                        0.65 * exp(-te * 1.35)
                    } else 0.0

                    val white = Random.nextDouble(-1.0, 1.0)
                    // Two-pole low-pass filter turns white noise into deep atmospheric thunder
                    lowPass1 += 0.022 * (white - lowPass1)
                    lowPass2 += 0.018 * (lowPass1 - lowPass2)

                    subPhase += (2.0 * Math.PI * subFreq) / sampleRate
                    val subRumble = sin(subPhase) * 0.35

                    val env = (primaryEnv + echoEnv).coerceAtMost(1.2)
                    val sample = (lowPass2 * 4.8 + subRumble) * env * intensity.coerceIn(0.2f, 1.0f)
                    buffer[i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
                }

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_AMBIENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(buffer.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep((durationSec * 1000).toLong() + 150L)
            } catch (_: Exception) {
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
                isPlaying = false
            }
        }
    }
}
