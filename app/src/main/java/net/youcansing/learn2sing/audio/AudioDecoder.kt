package net.youcansing.learn2sing.audio

import android.content.res.AssetFileDescriptor
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.min

/** Decodes an audio file (MP3, WAV, AAC…) to mono float samples at a given rate — what
 *  the iOS app's `monoSamples(at:sampleRate:)` does with AVAudioConverter. */
object AudioDecoder {
    fun decode(file: File, sampleRate: Int): FloatArray? =
        runCatching { MediaExtractor().apply { setDataSource(file.absolutePath) } }.getOrNull()
            ?.let { decode(it, sampleRate) }

    fun decode(fd: AssetFileDescriptor, sampleRate: Int): FloatArray? =
        runCatching { MediaExtractor().apply { setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) } }
            .getOrNull()?.let { decode(it, sampleRate) }

    private fun decode(extractor: MediaExtractor, targetRate: Int): FloatArray? {
        try {
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var encoding = android.media.AudioFormat.ENCODING_PCM_16BIT
            val out = FloatList()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    index >= 0 -> {
                        val buffer = codec.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                            val floats = buffer.asFloatBuffer()
                            val frames = floats.remaining() / channels
                            for (i in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) sum += floats.get(i * channels + c)
                                out.add(sum / channels)
                            }
                        } else {
                            val shorts = buffer.asShortBuffer()
                            val frames = shorts.remaining() / channels
                            for (i in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) sum += shorts.get(i * channels + c) / 32768f
                                out.add(sum / channels)
                            }
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            codec.stop()
            codec.release()
            val samples = out.toArray()
            if (samples.isEmpty()) return null
            return resample(samples, rate, targetRate)
        } catch (e: Exception) {
            return null
        } finally {
            extractor.release()
        }
    }

    /** Linear-interpolation resampling; ample for a click and an instrument sample. */
    fun resample(input: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || input.size < 2) return input
        val ratio = from.toDouble() / to
        val count = ((input.size - 1) / ratio).toInt() + 1
        val output = FloatArray(count)
        for (i in 0 until count) {
            val position = i * ratio
            val index = position.toInt()
            val frac = (position - index).toFloat()
            val a = input[index]
            val b = input[min(index + 1, input.size - 1)]
            output[i] = a + (b - a) * frac
        }
        return output
    }

    private class FloatList {
        private var data = FloatArray(1 shl 16)
        private var size = 0
        fun add(value: Float) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value
        }
        fun toArray(): FloatArray = data.copyOf(size)
    }
}
