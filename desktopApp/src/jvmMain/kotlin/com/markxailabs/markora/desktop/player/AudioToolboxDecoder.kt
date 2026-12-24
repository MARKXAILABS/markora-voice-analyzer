package com.markxailabs.markora.desktop.player

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Path

/** An AudioToolbox call returned [status] (an OSStatus, often a four-char code). Never carries the path. */
class DecodeException(val status: Int) : Exception("AudioToolbox status $status (${fourCc(status)})") {
    /** `fmt?` (kAudioFileUnsupportedDataFormatError): the file parses, its data format cannot be played here. */
    val unsupportedFormat: Boolean get() = fourCc(status) == "fmt?"
}

private fun fourCc(v: Int): String {
    val b = ByteArray(4) { (v ushr (24 - 8 * it)).toByte() }
    return if (b.all { it in 32..126 }) String(b, Charsets.ISO_8859_1) else "-"
}

/**
 * Apple AudioToolbox `ExtAudioFile` decode through JNA (D-21): m4a (AAC/ALAC), mp3, wav and Ogg/Vorbis to
 * interleaved s16 PCM at the file's own sample rate and channel count (mono or stereo; more channels are
 * refused, D-21 item 1). The codecs ship with macOS, so nothing is bundled and the bytes are only read.
 */
class AudioToolboxDecoder(path: Path) : PcmDecoder {
    private val file: Pointer
    override val sampleRate: Int
    override val channels: Int
    override val totalFrames: Long
    private val buf: Memory
    private val abl = Memory(24) // AudioBufferList with one AudioBuffer (64-bit layout)

    init {
        val bytes = path.toAbsolutePath().toString().toByteArray(Charsets.UTF_8)
        val url = CF.CFURLCreateFromFileSystemRepresentation(null, bytes, bytes.size.toLong(), 0)
            ?: throw DecodeException(STATUS_BAD_URL)
        val ref = PointerByReference()
        try {
            check(AT.ExtAudioFileOpenURL(url, ref))
        } finally {
            CF.CFRelease(url)
        }
        file = ref.value
        try {
            val asbd = Memory(ASBD_SIZE).apply { clear() }
            check(AT.ExtAudioFileGetProperty(file, PROP_FILE_DATA_FORMAT, IntByReference(ASBD_SIZE.toInt()), asbd))
            val rate = asbd.getDouble(0)
            val ch = asbd.getInt(28)
            if (ch !in 1..2 || rate < 1.0 || rate % 1.0 != 0.0) throw DecodeException(STATUS_UNSUPPORTED)
            sampleRate = rate.toInt()
            channels = ch
            val len = Memory(8).apply { clear() }
            check(AT.ExtAudioFileGetProperty(file, PROP_FILE_LENGTH_FRAMES, IntByReference(8), len))
            totalFrames = len.getLong(0)
            val client = Memory(ASBD_SIZE).apply {
                clear()
                setDouble(0, rate)
                setInt(8, FORMAT_LINEAR_PCM)
                setInt(12, FLAG_SIGNED_INTEGER or FLAG_PACKED)
                setInt(16, 2 * ch) // bytes per packet
                setInt(20, 1) // frames per packet
                setInt(24, 2 * ch) // bytes per frame
                setInt(28, ch)
                setInt(32, 16)
            }
            check(AT.ExtAudioFileSetProperty(file, PROP_CLIENT_DATA_FORMAT, ASBD_SIZE.toInt(), client))
            buf = Memory(CHUNK.toLong() * 2 * ch)
        } catch (e: Throwable) {
            AT.ExtAudioFileDispose(file)
            throw e
        }
    }

    /** Reads up to `out.size / channels` frames into [out]; returns frames read, 0 at the end. */
    fun read(out: ShortArray): Int {
        val want = minOf(out.size / channels, CHUNK)
        if (want == 0) return 0
        abl.setInt(0, 1) // mNumberBuffers
        abl.setInt(8, channels) // mBuffers[0].mNumberChannels
        abl.setInt(12, want * 2 * channels) // mDataByteSize
        abl.setPointer(16, buf) // mData
        val frames = IntByReference(want)
        check(AT.ExtAudioFileRead(file, frames, abl))
        val n = frames.value
        buf.read(0, out, 0, n * channels)
        return n
    }

    private val chunk = ShortArray(CHUNK * 2)

    override fun read(): ShortArray? {
        val n = read(chunk)
        return if (n == 0) null else chunk.copyOf(n * channels)
    }

    override fun seekToFrame(frame: Long): Long {
        val f = frame.coerceIn(0, maxOf(0, totalFrames))
        check(AT.ExtAudioFileSeek(file, f))
        return f
    }

    override fun close() {
        AT.ExtAudioFileDispose(file)
    }

    private fun check(status: Int) {
        if (status != 0) throw DecodeException(status)
    }

    @Suppress("FunctionName")
    private interface AudioToolbox : Library {
        fun ExtAudioFileOpenURL(url: Pointer, out: PointerByReference): Int
        fun ExtAudioFileGetProperty(f: Pointer, id: Int, size: IntByReference, data: Pointer): Int
        fun ExtAudioFileSetProperty(f: Pointer, id: Int, size: Int, data: Pointer): Int
        fun ExtAudioFileRead(f: Pointer, frames: IntByReference, bufferList: Pointer): Int
        fun ExtAudioFileSeek(f: Pointer, frame: Long): Int
        fun ExtAudioFileDispose(f: Pointer): Int
    }

    @Suppress("FunctionName")
    private interface CoreFoundation : Library {
        fun CFURLCreateFromFileSystemRepresentation(alloc: Pointer?, buffer: ByteArray, len: Long, isDirectory: Byte): Pointer?
        fun CFRelease(ref: Pointer)
    }

    private companion object {
        val AT: AudioToolbox by lazy {
            Native.load("/System/Library/Frameworks/AudioToolbox.framework/AudioToolbox", AudioToolbox::class.java)
        }
        val CF: CoreFoundation by lazy {
            Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", CoreFoundation::class.java)
        }

        const val ASBD_SIZE = 40L // AudioStreamBasicDescription
        const val CHUNK = 4096 // frames per read
        fun code(s: String): Int = s.fold(0) { a, c -> (a shl 8) or c.code }
        val PROP_FILE_DATA_FORMAT = code("ffmt")
        val PROP_FILE_LENGTH_FRAMES = code("#frm")
        val PROP_CLIENT_DATA_FORMAT = code("cfmt")
        val FORMAT_LINEAR_PCM = code("lpcm")
        const val FLAG_SIGNED_INTEGER = 1 shl 2
        const val FLAG_PACKED = 1 shl 3
        val STATUS_UNSUPPORTED = code("fmt?") // kAudioFileUnsupportedDataFormatError
        val STATUS_BAD_URL = code("url?")
    }
}
