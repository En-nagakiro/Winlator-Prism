package com.winlator.cmod.steam

import android.content.Context
import com.winlator.cmod.core.EnvVars
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/** Lightweight localhost relay for guest Steam achievement unlock events. */
object SteamSocial {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var socket: Socket? = null

    fun beginGuest(context: Context, env: EnvVars, appId: Int) {
        closeGuest()
        val nonce = UUID.randomUUID().toString()
        val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 120000 }
        server = listener
        env.put("LUDASHI_AGENT_PORT", listener.localPort)
        env.put("LUDASHI_AGENT_NONCE", nonce)
        env.put("LUDASHI_AGENT_FRIENDS", "0")
        Thread({
            try {
                while (server === listener) {
                    val peer = listener.accept().apply { soTimeout = 3000 }
                    val input = peer.getInputStream().bufferedReader()
                    val hello = runCatching { JSONObject(readBounded(input) ?: "{}") }.getOrDefault(JSONObject())
                    if (hello.optString("ev") != "hello" || hello.optString("nonce") != nonce) {
                        peer.close()
                        continue
                    }
                    socket = peer
                    peer.soTimeout = 0
                    listener.close()
                    while (!peer.isClosed) {
                        val line = readBounded(input) ?: break
                        if (server !== listener) break
                        runCatching { event(context, appId, JSONObject(line)) }
                    }
                    break
                }
            } catch (_: Exception) {
            } finally {
                runCatching { listener.close() }
                if (server === listener) {
                    runCatching { socket?.close() }
                    socket = null
                }
            }
        }, "SteamGuestEvents").apply { isDaemon = true }.start()
    }

    private fun readBounded(input: java.io.Reader): String? {
        val out = StringBuilder()
        while (out.length < 262144) {
            val c = input.read()
            if (c < 0) return null
            if (c == 10) return out.toString()
            out.append(c.toChar())
        }
        error("Oversized relay event")
    }

    private fun event(context: Context, appId: Int, o: JSONObject) {
        if (o.optString("ev") == "achievement") {
            SteamAchievements.surfaceUnlockPill(context, appId, o.optString("api"))
        }
    }

    fun reset() {
        closeGuest()
    }

    @JvmStatic
    fun closeGuest() {
        val old = server
        server = null
        runCatching {
            socket?.close()
            old?.close()
        }
        socket = null
    }
}
