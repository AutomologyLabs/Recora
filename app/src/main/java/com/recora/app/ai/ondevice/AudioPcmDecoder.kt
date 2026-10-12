package com.recora.app.ai.ondevice

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Decodes any Android-supported audio container (m4a/aac, mp3, ogg, wav...)
 * into 16 kHz mono 16-bit PCM — the exact format Vosk consumes — without
 * paying for a second round-trip through AudioTrack or a file transcode.
 */
object AudioPcmDecoder {

    private const val TARGET_SAMPLE_RATE = 16_000
    private const val TIMEOUT_US = 10_000L
    private const val MAX_STALL_ATTEMPTS = 1_000 // ~10s without progress => abort

    /** 10 minutes of 16 kHz mono PCM (~19 MB). Longer audio is rejected
     *  instead of exhausting RAM on a phone. */
    private const val MAX_DECODABLE_SAMPLES = TARGET_SAMPLE_RATE * 60 * 10

    data class PcmResult(
        val samples: ShortArray,
        val sampleRate: Int,
        val channelCount: Int
    )

    fun decodeTo16kMono(file: File): Result<ShortArray> {
        return try {
            val decoded = decode(file)
                ?: return Result.failure(IllegalStateException("No decodable audio track"))
            val mono = downmixToMono(decoded)
            val resampled = resampleLinear(mono, decoded.sampleRate, TARGET_SAMPLE_RATE)
            Result.success(resampled)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun decode(file: File): PcmResult? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()

                val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val info = MediaCodec.BufferInfo()
                val chunks = ArrayList<ShortArray>()

                var sawInputEOS = false
                var sawOutputEOS = false
                var stall = 0
                var totalSamples = 0

                while (!sawOutputEOS && stall < MAX_STALL_ATTEMPTS) {
                    var progressed = false

                    if (!sawInputEOS) {
                        val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (inIdx >= 0) {
                            progressed = true
                            val buf = codec.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEOS = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        outIdx >= 0 -> {
                            progressed = true
                            val out = codec.getOutputBuffer(outIdx)!!
                            out.rewind()
                            val shortCount = info.size / 2
                            val shorts = ShortArray(shortCount)
                            for (j in 0 until shortCount) {
                                shorts[j] = readLittleEndianShort(out)
                            }
                            chunks.add(shorts)
                            totalSamples += shortCount
                            if (totalSamples > MAX_DECODABLE_SAMPLES) {
                                throw IllegalStateException(
                                    "Audio longer than the on-device transcription limit"
                                )
                            }
                            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outIdx, false)
                            if (eos) sawOutputEOS = true
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || outIdx == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> {
                            progressed = true
                        }
                    }

                    stall = if (progressed) 0 else stall + 1
                }

                val total = chunks.sumOf { it.size }
                val all = ShortArray(total)
                var pos = 0
                for (c in chunks) {
                    c.copyInto(all, pos)
                    pos += c.size
                }
                return PcmResult(all, sampleRate, channels)
            } finally {
                try { codec.stop() } catch (_: Exception) {}
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun readLittleEndianShort(buf: ByteBuffer): Short {
        val b0 = buf.get().toInt() and 0xFF
        val b1 = buf.get().toInt() and 0xFF
        return ((b1 shl 8) or b0).toShort()
    }

    private fun downmixToMono(pcm: PcmResult): ShortArray {
        if (pcm.channelCount <= 1) return pcm.samples
        val frames = pcm.samples.size / pcm.channelCount
        val out = ShortArray(frames)
        for (i in 0 until frames) {
            var sum = 0
            for (c in 0 until pcm.channelCount) {
                sum += pcm.samples[i * pcm.channelCount + c]
            }
            out[i] = (sum / pcm.channelCount).toShort()
        }
        return out
    }

    /** Linear-interpolation resampler — plenty good enough for speech recognition. */
    fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate == toRate || input.isEmpty()) return input
        val outLength = (input.size.toLong() * toRate / fromRate).toInt()
        val out = ShortArray(outLength)
        val step = fromRate.toDouble() / toRate
        for (i in 0 until outLength) {
            val srcPos = i * step
            val i0 = srcPos.toInt()
            val i1 = (i0 + 1).coerceAtMost(input.size - 1)
            val frac = srcPos - i0
            val v = input[i0] * (1 - frac) + input[i1] * frac
            out[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
