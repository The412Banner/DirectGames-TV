package com.directgames.core

import com.directgames.retro.Consoles
import com.directgames.retro.RetroGames
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Takes games from a phone or a computer in the same network, through a page in its browser. It runs only while
 * the television shows its address, and only who has read the key there gets in.
 */
class Drop(private val told: (String, Float) -> Unit) {
    private val server = ServerSocket(0)
    private val key = SecureRandom().let { r -> String(CharArray(8) { "abcdefghjkmnpqrstuvwxyz23456789"[r.nextInt(31)] }) }
    @Volatile private var open = true
    /** Null without a network. */
    val address: String? get() = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.sortedBy { if (it.name.startsWith("eth") || it.name.startsWith("wlan")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.let { "http://${it.hostAddress}:${server.localPort}/$key" }

    init { thread(name = "drop", isDaemon = true) { while (open) { val s = runCatching { server.accept() }.getOrNull() ?: break; thread(isDaemon = true) { s.use { runCatching { serve(it) } } } } } }
    fun close() { open = false; runCatching { server.close() } }

    private fun line(i: InputStream): String { val b = StringBuilder(); while (b.length < 8192) { val c = i.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
    private fun answer(s: Socket, code: String, body: String, kind: String = "text/plain") { val b = body.toByteArray(); s.getOutputStream().apply { write("HTTP/1.1 $code\r\nContent-Type: $kind; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\nReferrer-Policy: no-referrer\r\n\r\n".toByteArray()); write(b); flush() } }

    private fun serve(s: Socket) {
        s.soTimeout = 60_000
        val i = BufferedInputStream(s.getInputStream(), 1 shl 16)
        val (method, target) = line(i).split(' ').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        var length = -1L
        for (n in 0 until 100) { val h = line(i); if (h.isEmpty()) break; if (h.startsWith("content-length:", true)) length = h.substringAfter(':').trim().toLongOrNull() ?: -1 }
        val path = target.substringBefore('?')
        if (!path.startsWith("/$key")) return answer(s, "404 Not Found", "Not here")
        if (method == "GET") return answer(s, "200 OK", PAGE.replace("{OPTIONS}", options()), "text/html")
        if (method != "POST" || length < 0) return answer(s, "400 Bad Request", "?")
        val q = target.substringAfter('?', "").split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
        val name = File(q["n"].orEmpty().replace('\\', '/')).name
        val folder = q["c"].orEmpty().let { c -> if (c == "bios") "bios" else Consoles.of(c)?.id }
        if (name.isEmpty() || name.startsWith(".") || folder == null) return answer(s, "400 Bad Request", "This file has no name")
        val dir = File(RetroGames.roms, folder).apply { mkdirs() }
        if (!dir.isDirectory) return answer(s, "500 Error", "The TV app may not write to its storage yet")
        if (dir.usableSpace < length + 300_000_000) return answer(s, "507 Full", "Not enough room on the TV")
        val part = File(dir, "$name.part")
        try {
            var left = length; val b = ByteArray(1 shl 18); var said = 0L
            part.outputStream().use { o ->
                while (left > 0) {
                    val n = i.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (n < 0) break
                    o.write(b, 0, n); left -= n
                    val now = System.currentTimeMillis(); if (now - said > 300) { said = now; told(name, 1 - left.toFloat() / length.coerceAtLeast(1)) }
                }
            }
            if (left > 0 || !part.renameTo(File(dir, name))) return answer(s, "500 Error", "The file did not arrive whole")
            told(name, 1f)
            answer(s, "200 OK", "ok")
        } finally { part.delete() }
    }

    private fun options() = Consoles.all.filter { it.playable }.sortedBy { it.title }.joinToString("") { "<option value=\"${it.id}\" data-e=\"${it.files.joinToString(" ")}\">${it.title}</option>" } + "<option value=\"bios\">BIOS files</option>"

    private companion object {
        val PAGE = """<!doctype html><meta name=viewport content="width=device-width,initial-scale=1"><title>DirectGames-TV</title><style>
body{background:#0b0f1a;color:#fff;font:17px system-ui;margin:0;padding:24px;max-width:560px;margin:auto}h1{font-size:26px}label{display:block;margin:18px 0 6px;color:#b6c2d9}
select,input,button{width:100%;box-sizing:border-box;font:inherit;padding:14px;border-radius:12px;border:1px solid #2c3650;background:#151c2e;color:#fff}button{margin-top:22px;background:#22d3ee;color:#00252c;font-weight:700;border:0}
button:disabled{opacity:.5}li{margin:8px 0;color:#b6c2d9;overflow-wrap:anywhere}ul{padding-left:18px}</style>
<h1>Send games to your TV</h1><label>Console</label><select id=c>{OPTIONS}</select><label>Files</label><input id=f type=file multiple><button id=b>Send</button><ul id=l></ul>
<script>const q=s=>document.querySelector(s);q('#b').onclick=async()=>{const all=[...q('#f').files];if(!all.length)return;q('#b').disabled=true;
for(const f of all){const li=document.createElement('li');li.textContent=f.name;q('#l').prepend(li);
await new Promise(done=>{const x=new XMLHttpRequest;x.open('POST',location.pathname+'?c='+q('#c').value+'&n='+encodeURIComponent(f.name));
x.upload.onprogress=e=>li.textContent=f.name+' – '+Math.round(100*e.loaded/e.total)+' %';x.onload=()=>{li.textContent=f.name+(x.status==200?' ✓':' – '+x.responseText);done()};x.onerror=()=>{li.textContent=f.name+' – the connection broke off';done()};x.send(f)})}
q('#b').disabled=false;q('#f').value=''}</script>"""
    }
}
