package com.directgames.beam

import java.nio.ByteBuffer

/**
 * What a device and a television say to each other while a game is played from one on the other: small packets
 * (UDP) in the home network, each with its kind in the first byte. The same file is in DirectGames and in
 * DirectGames-TV.
 */
object Wire {
    const val VERSION = 2
    /** Where a television listens. A device asks every address of the home network for it: some boxes never say their name by themselves, and some routers keep that from others. */
    const val PORT = 47_821
    /** A packet as large as goes through any network in one piece. */
    const val PART = 1180

    /** Device: who it is, size, pictures a second, kind of video, its head. Until [READY] comes. */
    const val HELLO = 1
    const val READY = 2
    /** Device: one part of a picture. Picture, part, parts, is a whole picture, when it was made and when it was packed. */
    const val VIDEO = 3
    /** Television: these parts did not come. */
    const val AGAIN = 4
    /** Television: too much is missing, a whole picture please. */
    const val WHOLE = 5
    /** Television asks for the time; the device answers with both times. */
    const val TIME = 6
    const val TIME_IS = 7
    /** Television: what a controller does. */
    const val PAD = 8
    const val RUMBLE = 9
    const val BYE = 10
    /** Television, once a second: how it went. */
    const val REPORT = 11

    /** Device: is there a television? */
    const val WHO = 12
    /** Television: [READY_FOR_MORE], [SHOWS] or [PLAYS], its name, its number, the game. */
    const val HERE = 13
    const val READY_FOR_MORE = 0
    /** A game of a device, which others can watch. */
    const val SHOWS = 1
    /** One of its own. */
    const val PLAYS = 2
    /** Another device, once a second: its number and name, and what it wants: [PLAY] with a controller, [WATCH], or both. */
    const val JOIN = 14
    const val PLAY = 1
    const val WATCH = 2
    /** Television to that: which player it is (0 = none), whether there is a picture, the game. */
    const val JOINED = 15
    /** Device: number, then stereo sound at 48000, 16 bit. */
    const val SOUND = 16
    /** Television: the user there has not allowed this device yet. */
    const val ASKS = 17
    /** Device: whether the television shows its numbers. */
    const val NUMBERS = 18
    /** Device, every second or so: its number and name. It will show its games here; none runs yet. */
    const val LINK = 19
    /** Television: the controllers there as JSON, each with its number for [PAD]. See [Seat]. */
    const val SEATS = 20
    /** Device: who is which player in its game, as JSON; the television shows the same list. */
    const val PLAYERS = 21
    /** Television: this one is to be that player. */
    const val ASSIGN = 22
    /** Device: its number; wants to see small what is shown. */
    const val LOOK = 23
    /** Television: number of the picture, part, parts, and a piece of a JPEG. */
    const val LOOKS = 24
    /** Television: its controller asks for the game's menu. Device: that cannot be seen there, so open your own. */
    const val MENU = 25

    const val VIDEO_HEAD = 1 + 4 + 2 + 2 + 1 + 8 + 8

    fun now() = System.nanoTime() / 1000
    fun packet(kind: Int, size: Int = 64): ByteBuffer = ByteBuffer.allocate(size).put(kind.toByte())
    fun ByteBuffer.text(s: String): ByteBuffer { val b = s.toByteArray().let { if (it.size > 200) it.copyOf(200) else it }; return put(b.size.toByte()).put(b) }
    fun ByteBuffer.text(): String { val b = ByteArray(get().toInt() and 0xff); get(b); return String(b) }
}

/** Cuts pictures of a video into packets, and keeps the last ones for what gets lost. */
class Cutter {
    private val sent = arrayOfNulls<Array<ByteArray>>(256)
    private var number = 0
    fun cut(b: ByteBuffer, made: Long, packed: Long, key: Boolean): Array<ByteArray>? {
        val parts = (b.remaining() + Wire.PART - 1) / Wire.PART
        if (parts !in 1..0xffff) return null
        val n = number++
        val all = Array(parts) { p ->
            val size = minOf(Wire.PART, b.remaining())
            val a = ByteArray(Wire.VIDEO_HEAD + size)
            ByteBuffer.wrap(a).put(Wire.VIDEO.toByte()).putInt(n).putShort(p.toShort()).putShort(parts.toShort()).put(if (key) 1 else 0).putLong(made).putLong(packed)
            b.get(a, Wire.VIDEO_HEAD, size)
            a
        }
        synchronized(sent) { sent[n % sent.size] = all }
        return all
    }
    /** What [Wire.AGAIN] asks for, after its kind. */
    fun again(b: ByteBuffer): List<ByteArray> {
        val n = b.int; val count = b.get().toInt() and 0xff
        val all = synchronized(sent) { sent[(n and 0x7fffffff) % sent.size] } ?: return emptyList()
        // Overwritten by a later one already.
        if (ByteBuffer.wrap(all[0], 1, 4).int != n) return emptyList()
        return (0 until count).mapNotNull { all.getOrNull(b.short.toInt() and 0xffff) }
    }
}

/** Somebody with a controller: [key] is the same each time, [where] says where it is. [player] from 0, -1 = plays not. [number]: how the television counts it. */
data class Seat(val key: String, val name: String, val where: String, val player: Int, val number: Int = 0, val busy: Boolean = false) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject().put("k", key).put("n", name).put("w", where).put("p", player).put("i", number).put("b", busy)
    companion object {
        const val REMOTE = "remote"
        fun write(all: List<Seat>): ByteArray = org.json.JSONArray(all.map { it.toJson() }).toString().toByteArray()
        fun read(b: ByteBuffer): List<Seat> { val a = org.json.JSONArray(String(ByteArray(b.remaining()).also { b.get(it) })); return (0 until minOf(a.length(), 16)).map { a.getJSONObject(it) }.map { Seat(it.getString("k"), it.getString("n"), it.getString("w"), it.optInt("p"), it.optInt("i"), it.optBoolean("b")) } }
    }
}

/** How long things took in the last second, in milliseconds on average, and what was lost. */
data class Times(val fps: Float = 0f, val encode: Float = 0f, val net: Float = 0f, val decode: Float = 0f, val show: Float = 0f, val worst: Float = 0f, val trip: Float = 0f, val lost: Int = 0, val asked: Int = 0, val whole: Int = 0, val mbit: Float = 0f) {
    val all get() = encode + net + decode + show
    override fun toString() = String.format(java.util.Locale.US, "%.0f fps, %.1f ms (make %.1f, net %.1f, decode %.1f, show %.1f; worst %.1f), trip %.1f ms, %.1f Mbit/s, parts late %d, asked again %d, whole %d", fps, all, encode, net, decode, show, worst, trip, mbit, lost, asked, whole)
}
