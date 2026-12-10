package com.doodledisaster.app.net

import com.doodledisaster.core.online.Transport
import com.doodledisaster.core.online.TransportListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/** WebSocket real para Android. Una instancia por conexión; el cliente OkHttp se comparte. */
class OkHttpTransport(private val client: OkHttpClient = shared) : Transport {
    @Volatile private var ws: WebSocket? = null

    override fun connect(url: String, listener: TransportListener) {
        val request = try { Request.Builder().url(url).build() } catch (e: IllegalArgumentException) { listener.onClosed(); return }
        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()
            override fun onMessage(webSocket: WebSocket, text: String) = listener.onMessage(text)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = listener.onClosed()
        })
    }

    override fun send(text: String): Boolean = ws?.send(text) ?: false

    override fun close() { ws?.cancel() }

    companion object {
        val shared: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)       // WebSocket: sin timeout de lectura
                .pingInterval(20, TimeUnit.SECONDS)           // mantiene vivo el NAT del operador
                .build()
        }
    }
}
