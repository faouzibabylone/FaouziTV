package com.faouzi.tv.util

import androidx.compose.ui.graphics.asImageBitmap
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * Petit formulaire servi par la Fire TV sur le Wi-Fi de la maison : on scanne le QR code avec le téléphone,
 * on remplit les champs là-bas (copier-coller possible), et la Fire TV reçoit les valeurs.
 * Rien ne passe par internet. L'adresse contient un code aléatoire à usage unique.
 */
class PhoneForm(
    private val title: String,
    private val intro: String,
    private val fields: List<Field>,
    /** Appelé sur un fil d'arrière-plan avec les valeurs : renvoie null si c'est bon, sinon le message d'erreur. */
    private val onSubmit: (Map<String, String>) -> String?,
) {
    data class Field(val name: String, val label: String, val password: Boolean = false, val value: String = "")

    private val code: String = run {
        val r = SecureRandom(); val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        (1..10).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }
    @Volatile private var server: ServerSocket? = null
    @Volatile var done = false
        private set

    /** Démarre le serveur et renvoie l'adresse à mettre dans le QR code, ou null sans Wi-Fi. */
    fun start(): String? {
        val ip = localIp() ?: return null
        val s = try { ServerSocket(8765) } catch (e: Exception) { try { ServerSocket(0) } catch (e2: Exception) { return null } }
        server = s
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (e: Exception) { break }
                Thread({ handle(c) }, "phone-form-req").apply { isDaemon = true }.start()
            }
        }, "phone-form").apply { isDaemon = true }.start()
        return "http://$ip:${s.localPort}/$code"
    }

    fun stop() { try { server?.close() } catch (_: Exception) { } }

    private fun handle(c: Socket) {
        c.use { sock ->
            try {
                sock.soTimeout = 15_000
                val input = BufferedInputStream(sock.getInputStream())
                val head = readHead(input) ?: return
                val lines = head.split("\r\n")
                val (method, path) = lines.first().split(' ').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
                val length = lines.firstOrNull { it.startsWith("content-length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                if (path.substringBefore('?') != "/$code") { respond(sock, 404, page("Lien expiré", "<p>Rescanne le QR code affiché sur la télé.</p>")); return }
                if (method == "POST" && length in 1..20_000) {
                    val body = ByteArray(length); var read = 0
                    while (read < length) { val n = input.read(body, read, length - read); if (n < 0) break; read += n }
                    val values = parse(String(body, 0, read, Charsets.UTF_8))
                    val err = if (done) null else onSubmit(values)
                    if (err == null) {
                        done = true
                        respond(sock, 200, page("C'est envoyé ✓", "<p>Regarde ta télé, FaouziTV continue tout seul.</p><p>Tu peux fermer cette page.</p>"))
                        Thread { Thread.sleep(1500); stop() }.start()
                    } else respond(sock, 200, form(values, err))
                } else respond(sock, 200, if (done) page("Déjà envoyé ✓", "<p>Regarde ta télé.</p>") else form(emptyMap(), null))
            } catch (_: Exception) { }
        }
    }

    private fun readHead(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream(); var last4 = 0
        while (out.size() < 16_000) {
            val b = input.read(); if (b < 0) return null
            out.write(b); last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return String(out.toByteArray(), Charsets.ISO_8859_1)
        }
        return null
    }

    private fun parse(body: String): Map<String, String> = body.split('&').mapNotNull {
        val i = it.indexOf('='); if (i <= 0) null
        else URLDecoder.decode(it.substring(0, i), "UTF-8") to URLDecoder.decode(it.substring(i + 1), "UTF-8").trim()
    }.toMap()

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun form(values: Map<String, String>, error: String?): String {
        val inputs = fields.joinToString("") { f ->
            val v = if (f.password) "" else esc(values[f.name] ?: f.value)
            """<label>${esc(f.label)}<input name="${f.name}" value="$v" type="${if (f.password) "password" else "text"}" autocapitalize="off" autocorrect="off" spellcheck="false"></label>"""
        }
        val err = error?.let { """<p class="err">${esc(it)}</p>""" } ?: ""
        return page(title, """<p>${esc(intro)}</p>$err<form method="post">$inputs<button>Envoyer à la télé</button></form>""")
    }

    private fun page(h: String, body: String) = """<!doctype html><html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>FaouziTV</title><style>
body{background:#0B0B0F;color:#fff;font-family:system-ui,sans-serif;margin:0;padding:24px 16px;max-width:520px}
h1{font-size:22px;margin:0 0 8px}h1 span{color:#FF7A00}p{color:#B0B0BA;line-height:1.45}
label{display:block;margin:14px 0 0;color:#B0B0BA;font-size:14px}
input{display:block;width:100%;box-sizing:border-box;margin-top:6px;padding:12px;font-size:16px;border-radius:8px;border:1px solid #444;background:#1A1A22;color:#fff}
button{margin-top:20px;width:100%;padding:14px;font-size:17px;font-weight:700;border:0;border-radius:8px;background:#FF7A00;color:#fff}
.err{color:#FF6B6B}</style></head><body><h1>Faouzi<span>TV</span> · ${esc(h)}</h1>$body</body></html>"""

    private fun respond(sock: Socket, status: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status ${if (status == 200) "OK" else "Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        sock.getOutputStream().apply { write(head.toByteArray(Charsets.ISO_8859_1)); write(bytes); flush() }
    }

    companion object {
        /** Adresse de la Fire TV sur le réseau local (Wi-Fi ou Ethernet). */
        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        } catch (e: Exception) { null }

        /** QR code en image pour Compose. */
        fun qr(text: String, size: Int = 360): androidx.compose.ui.graphics.ImageBitmap? = try {
            val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size)
            val px = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            android.graphics.Bitmap.createBitmap(px, m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        } catch (e: Exception) { null }
    }
}
