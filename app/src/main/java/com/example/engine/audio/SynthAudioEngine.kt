package com.example.engine.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import com.example.engine.model.SongChart
import com.example.engine.model.SynthStyle
import com.example.engine.timing.TimingEngine
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

/**
 * Low-latency PCM AudioTrack synthesis engine.
 * Generates beat-locked backing music synchronized to BPM/Stops/TimingEngine,
 * mixes sub-10ms polyphonic hitsounds directly on the audio thread, and provides
 * AudioTimestamp + nanoTime interpolated playback clocks.
 */
class SynthAudioEngine {

    companion object {
        const val SAMPLE_RATE = 44100
        private const val LEAD_IN_MS = 1800.0
    }

    enum class HitSfxType {
        TAP,
        HOLD_TICK,
        MINE_HIT,
        METRONOME
    }

    private data class ActiveSfxVoice(
        val type: HitSfxType,
        var sampleIndex: Int = 0,
        val totalSamples: Int,
        val pitchMultiplier: Float = 1f
    )

    private var audioTrack: AudioTrack? = null
    private var audioThread: Thread? = null
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)

    @Volatile
    var musicVolume: Float = 0.85f

    @Volatile
    var hitsoundVolume: Float = 0.80f

    private val pendingSfxQueue = ConcurrentLinkedQueue<ActiveSfxVoice>()
    private val totalFramesWritten = AtomicLong(0L)
    private val lastTimestampFramePos = AtomicLong(0L)
    private val lastTimestampNano = AtomicLong(0L)
    private val audioTimestamp = AudioTimestamp()

    @Volatile
    private var startOffsetFrames: Long = 0L

    @Volatile
    private var currentLeadInMs: Double = LEAD_IN_MS

    @Volatile
    private var lastSyncedSongMs: Double = -LEAD_IN_MS

    @Volatile
    private var lastSyncNano: Long = 0L

    fun startChartAudio(
        chart: SongChart,
        timingEngine: TimingEngine,
        initialMusicVolume: Float,
        initialHitsoundVolume: Float
    ) {
        stop()
        musicVolume = initialMusicVolume
        hitsoundVolume = initialHitsoundVolume
        currentLeadInMs = LEAD_IN_MS
        lastSyncedSongMs = -LEAD_IN_MS
        lastSyncNano = System.nanoTime()
        isPaused.set(false)
        isRunning.set(true)
        totalFramesWritten.set(0L)
        startOffsetFrames = 0L

        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        // Small low-latency buffer (~11-23ms)
        val bufferBytes = max(minBuf, 1024 * 2)

        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        audioTrack = track
        track.play()

        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkSamples = 256 // ~5.8ms per chunk for rapid hitsound mixing
            val mixBuffer = FloatArray(chunkSamples)
            val pcmOut = ShortArray(chunkSamples)
            val activeVoices = mutableListOf<ActiveSfxVoice>()
            var frameCursor = 0L

            while (isRunning.get()) {
                if (isPaused.get()) {
                    Thread.sleep(10)
                    continue
                }

                // Drain queued hitsounds
                while (true) {
                    val voice = pendingSfxQueue.poll() ?: break
                    if (activeVoices.size < 16) activeVoices += voice
                }

                for (i in 0 until chunkSamples) {
                    val absoluteSample = frameCursor + i
                    val timeMs = (absoluteSample * 1000.0 / SAMPLE_RATE) - currentLeadInMs
                    var sample = 0f

                    if (musicVolume > 0.01f && timeMs >= -400.0 && timeMs <= chart.durationMs + 500.0) {
                        sample += synthesizeChartSample(timeMs, chart.synthStyle, timingEngine) * musicVolume * 0.55f
                    }

                    // Mix polyphonic hitsounds
                    var vIdx = activeVoices.size - 1
                    while (vIdx >= 0) {
                        val v = activeVoices[vIdx]
                        sample += synthesizeSfxSample(v) * hitsoundVolume * 0.65f
                        v.sampleIndex++
                        if (v.sampleIndex >= v.totalSamples) {
                            activeVoices.removeAt(vIdx)
                        }
                        vIdx--
                    }

                    // Soft clip
                    val clipped = tanh(sample.toDouble()).toFloat()
                    pcmOut[i] = (clipped * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }

                val written = track.write(pcmOut, 0, chunkSamples, AudioTrack.WRITE_BLOCKING)
                if (written > 0) {
                    frameCursor += written
                    totalFramesWritten.set(frameCursor)
                    if (track.getTimestamp(audioTimestamp)) {
                        lastTimestampFramePos.set(audioTimestamp.framePosition)
                        lastTimestampNano.set(audioTimestamp.nanoTime)
                    }
                }
            }
        }, "PulseStepAudioThread").apply { start() }
    }

    fun startCalibrationMetronome(hitsoundVol: Float = 0.85f) {
        stop()
        musicVolume = 0f
        hitsoundVolume = hitsoundVol
        currentLeadInMs = 0.0
        isPaused.set(false)
        isRunning.set(true)

        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferBytes = max(minBuf, 1024 * 2)
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        audioTrack = track
        track.play()

        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkSamples = 256
            val pcmOut = ShortArray(chunkSamples)
            var frameCursor = 0L
            val samplesPerBeat = SAMPLE_RATE / 2 // 120 BPM = 500ms

            while (isRunning.get()) {
                for (i in 0 until chunkSamples) {
                    val sampleInBeat = ((frameCursor + i) % samplesPerBeat).toInt()
                    val beatNum = ((frameCursor + i) / samplesPerBeat).toInt()
                    val env = exp(-sampleInBeat / (SAMPLE_RATE * 0.025f))
                    val freq = if (beatNum % 4 == 0) 1320f else 880f
                    val s = if (sampleInBeat < SAMPLE_RATE * 0.09) {
                        sin(2f * PI.toFloat() * freq * sampleInBeat / SAMPLE_RATE) * env * hitsoundVolume * 0.7f
                    } else 0f
                    pcmOut[i] = (s * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }
                val written = track.write(pcmOut, 0, chunkSamples, AudioTrack.WRITE_BLOCKING)
                if (written > 0) {
                    frameCursor += written
                    totalFramesWritten.set(frameCursor)
                    if (track.getTimestamp(audioTimestamp)) {
                        lastTimestampFramePos.set(audioTimestamp.framePosition)
                        lastTimestampNano.set(audioTimestamp.nanoTime)
                    }
                }
            }
        }, "PulseStepCalibThread").apply { start() }
    }

    fun triggerHitSound(type: HitSfxType = HitSfxType.TAP, pitchMultiplier: Float = 1f) {
        val totalSamples = when (type) {
            HitSfxType.TAP -> (SAMPLE_RATE * 0.055).toInt()
            HitSfxType.HOLD_TICK -> (SAMPLE_RATE * 0.030).toInt()
            HitSfxType.MINE_HIT -> (SAMPLE_RATE * 0.160).toInt()
            HitSfxType.METRONOME -> (SAMPLE_RATE * 0.070).toInt()
        }
        pendingSfxQueue.offer(ActiveSfxVoice(type, 0, totalSamples, pitchMultiplier))
    }

    fun pause() {
        isPaused.set(true)
        runCatching { audioTrack?.pause() }
    }

    fun resume() {
        isPaused.set(false)
        runCatching { audioTrack?.play() }
    }

    /**
     * Returns hardware-interpolated song playback position in milliseconds.
     */
    fun getPlaybackTimeMs(): Double {
        val track = audioTrack ?: return -currentLeadInMs
        val tsFrame = lastTimestampFramePos.get()
        val tsNano = lastTimestampNano.get()
        if (tsNano > 0L && !isPaused.get()) {
            val elapsedNs = (System.nanoTime() - tsNano).coerceIn(0L, 120_000_000L)
            val interpFrames = tsFrame + (elapsedNs * SAMPLE_RATE / 1_000_000_000.0)
            return (interpFrames * 1000.0 / SAMPLE_RATE) - currentLeadInMs
        }
        val headFrames = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        return (headFrames * 1000.0 / SAMPLE_RATE) - currentLeadInMs
    }

    fun stop() {
        isRunning.set(false)
        isPaused.set(false)
        pendingSfxQueue.clear()
        runCatching { audioThread?.join(250) }
        audioThread = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
        lastTimestampNano.set(0L)
        lastTimestampFramePos.set(0L)
    }

    private fun synthesizeSfxSample(v: ActiveSfxVoice): Float {
        val t = v.sampleIndex.toFloat() / SAMPLE_RATE
        return when (v.type) {
            HitSfxType.TAP -> {
                val env = exp(-t * 95f)
                val click = sin(2f * PI.toFloat() * (1450f * v.pitchMultiplier) * t)
                val body = sin(2f * PI.toFloat() * (420f * v.pitchMultiplier) * t) * 0.5f
                (click * 0.65f + body) * env
            }
            HitSfxType.HOLD_TICK -> {
                val env = exp(-t * 140f)
                sin(2f * PI.toFloat() * 1900f * t) * env * 0.45f
            }
            HitSfxType.MINE_HIT -> {
                val env = exp(-t * 20f)
                val buzz = sin(2f * PI.toFloat() * 110f * t) + sin(2f * PI.toFloat() * 163f * t)
                val noise = (((v.sampleIndex * 1103515245 + 12345) and 0x7fff) / 16384f - 1f) * 0.5f
                (buzz * 0.5f + noise) * env
            }
            HitSfxType.METRONOME -> {
                val env = exp(-t * 60f)
                sin(2f * PI.toFloat() * 1000f * t) * env
            }
        }
    }

    /**
     * Synthesizes beat-locked backing audio synced to TimingEngine BPM and Stops.
     */
    private fun synthesizeChartSample(
        timeMs: Double,
        style: SynthStyle,
        timingEngine: TimingEngine
    ): Float {
        if (timeMs < 0.0) {
            // 4-beat countdown tick during lead-in!
            val firstBpm = timingEngine.bpmSegments.first().bpm
            val beatDurMs = 60_000.0 / firstBpm
            val beatPos = timeMs / beatDurMs
            val beatIdx = floor(beatPos)
            val fracMs = (beatPos - beatIdx) * beatDurMs
            if (fracMs in 0.0..45.0) {
                val t = (fracMs / 1000.0).toFloat()
                return sin(2f * PI.toFloat() * 980f * t) * exp(-t * 90f) * 0.45f
            }
            return 0f
        }

        val state = timingEngine.stateAtTimeMs(timeMs)
        val beat = state.beat
        val bpm = state.bpm
        val beatFrac = beat - floor(beat)
        val beatInt = floor(beat).toInt()
        val secInBeat = (beatFrac * 60.0 / bpm).toFloat()

        // Kick on every beat (0, 1, 2, 3)
        val kickEnv = exp(-secInBeat * 22f)
        val kickFreq = 52f + 115f * exp(-secInBeat * 38f)
        val kick = sin(2f * PI.toFloat() * kickFreq * secInBeat) * kickEnv * 0.65f

        // Snare on beats 1 and 3
        val snare = if (beatInt % 2 == 1) {
            val snEnv = exp(-secInBeat * 28f)
            val tone = sin(2f * PI.toFloat() * 210f * secInBeat)
            val hash = ((timeMs * 44.1).toInt() * 1664525 + 1013904223)
            val noise = ((hash ushr 16) and 0xFF) / 128f - 1f
            (tone * 0.4f + noise * 0.5f) * snEnv * 0.42f
        } else 0f

        // Hi-hat on 8th notes
        val eighthFrac = (beat * 2.0) - floor(beat * 2.0)
        val secInEighth = (eighthFrac * 30.0 / bpm).toFloat()
        val hatEnv = exp(-secInEighth * 65f)
        val hatHash = ((timeMs * 88.2).toInt() * 1103515245 + 12345)
        val hatNoise = ((hatHash ushr 16) and 0xFF) / 128f - 1f
        val hat = hatNoise * hatEnv * 0.14f

        // Style-specific bass + synth arp
        val progression = when (style) {
            SynthStyle.SYNTHWAVE -> floatArrayOf(110f, 87.31f, 98f, 130.81f) // A2, F2, G2, C3
            SynthStyle.FUNK_GROOVE -> floatArrayOf(146.83f, 130.81f, 116.54f, 130.81f) // D3, C3, Bb2, C3
            SynthStyle.HYPER_TRANCE -> floatArrayOf(130.81f, 146.83f, 164.81f, 196f)
            SynthStyle.CYBER_MATRIX -> floatArrayOf(98f, 116.54f, 130.81f, 146.83f)
            SynthStyle.OMEGA_CORE -> floatArrayOf(82.41f, 92.50f, 110f, 123.47f)
        }
        val barIdx = (beatInt / 4) % progression.size
        val rootFreq = progression[barIdx]
        val secAbs = (timeMs / 1000.0).toFloat()
        val bassEnv = (1f - beatFrac.toFloat() * 0.35f)
        val bass = sin(2f * PI.toFloat() * rootFreq * secAbs) * 0.30f * bassEnv

        // 16th-note melodic arp
        val step16 = floor(beat * 4.0).toInt()
        val arpMult = when (step16 % 4) {
            0 -> 2f
            1 -> 2.5f
            2 -> 3f
            else -> 4f
        }
        val step16Frac = (beat * 4.0) - floor(beat * 4.0)
        val secIn16 = (step16Frac * 15.0 / bpm).toFloat()
        val arpEnv = exp(-secIn16 * 18f)
        val arpPhase = 2f * PI.toFloat() * (rootFreq * arpMult) * secAbs
        val arpWave = sin(arpPhase) * 0.6f + sin(arpPhase * 2f) * 0.25f
        val arp = if (state.isStopped) 0f else arpWave * arpEnv * 0.22f

        return kick + snare + hat + bass + arp
    }
}
