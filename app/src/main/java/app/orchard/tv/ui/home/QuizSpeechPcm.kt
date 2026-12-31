package app.orchard.tv.ui.home

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.FileDescriptor
import java.nio.ByteOrder
import kotlin.math.abs

/** ~9.5 dB for speech, with a soft knee and 1 dB of headroom for transients. */
internal fun speechGain(sample: Short, common:Boolean = false): Short {
    val x = abs(sample.toInt()) * (if (common) 2 else 3)
    val extra = x - 21000
    val y = if (extra <= 0) x else 21000 + (8000 * extra) / (8000 + extra)
    return (if (sample < 0) -y else y).toShort()
}

/** The verified packs contain only 24 kHz mono MP3. Keep one small PCM stream on the voice worker.
 * Unsupported formats or missing codecs fall back to MediaPlayer with an independent MP3. */
@android.annotation.TargetApi(21)
@Suppress("DEPRECATION")
internal object QuizSpeechPcm {
    private const val RATE = 24000
    private const val MONO = AudioFormat.CHANNEL_OUT_MONO
    private const val PCM = AudioFormat.ENCODING_PCM_16BIT

    fun play(fd: FileDescriptor, start: Long, size: Long, common:Boolean = false, active: () -> Boolean) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(fd, start, size)
            val fmt = extractor.getTrackFormat(0)
            require(fmt.getString(MediaFormat.KEY_MIME) == "audio/mpeg")
            extractor.selectTrack(0)
            val codec = MediaCodec.createDecoderByType("audio/mpeg")
            try {
                codec.configure(fmt, null, null, 0)
                codec.start()
                val min = AudioTrack.getMinBufferSize(RATE, MONO, PCM)
                check(min > 0)
                val track = AudioTrack(AudioManager.STREAM_MUSIC, RATE, MONO, PCM, maxOf(min, 8192), AudioTrack.MODE_STREAM)
                try {
                    check(track.state == AudioTrack.STATE_INITIALIZED)
                    stream(extractor, codec, track, common, active)
                } finally {
                    runCatching { track.pause(); track.flush() }
                    track.release()
                }
            } finally { codec.release() }
        } finally { extractor.release() }
    }

    private fun stream(src: MediaExtractor, codec: MediaCodec, track: AudioTrack, common:Boolean, active: () -> Boolean) {
        val info = MediaCodec.BufferInfo()
        var end = false
        var samples = 0
        val part = ShortArray(1152)
        var deadline = SystemClock.elapsedRealtime() + 2500
        while (active()) {
            check(SystemClock.elapsedRealtime() < deadline)
            if (!end) {
                val index = codec.dequeueInputBuffer(3000)
                if (index >= 0) {
                    val buf = checkNotNull(codec.getInputBuffer(index))
                    buf.clear()
                    val length = src.readSampleData(buf, 0)
                    end = length < 0
                    if (end) codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else {
                        codec.queueInputBuffer(index, 0, length, src.sampleTime, 0)
                        src.advance()
                    }
                }
            }
            val index = codec.dequeueOutputBuffer(info, 10000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val fmt = codec.outputFormat
                check(fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) == RATE &&
                    fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1 &&
                    (!fmt.containsKey("pcm-encoding") || fmt.getInteger("pcm-encoding") == PCM))
            }
            if (index < 0) continue
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val buf = checkNotNull(codec.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val pcm = buf.asShortBuffer()
                    if (samples == 0 && pcm.hasRemaining()) track.play()
                    while (pcm.hasRemaining() && active()) {
                        val count = minOf(part.size, pcm.remaining())
                        for (i in 0 until count) part[i] = speechGain(pcm.get(),common)
                        var pos = 0
                        while (pos < count && active()) {
                            val n = track.write(part, pos, count - pos)
                            check(n > 0)
                            pos += n
                            samples += n
                        }
                    }
                    deadline = SystemClock.elapsedRealtime() + 2500
                }
            } finally { codec.releaseOutputBuffer(index, false) }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (!active()) return
        check(samples > 0)
        while (active() && track.playbackHeadPosition < samples) {
            check(SystemClock.elapsedRealtime() < deadline)
            SystemClock.sleep(12)
        }
    }
}
