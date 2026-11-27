package com.example.data.lab

import com.example.domain.model.LocalPracticeServerState
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Safe in-app defensive practice server bound STRICTLY to loopback `127.0.0.1`.
 * Never accessible from Wi-Fi/LAN or external networks.
 *
 * Endpoints:
 * - `/` and `/missing-headers`: intentionally omits HTTP security headers & exposes an
 *   outdated `Server: Apache/2.4.49 (Unix)` banner for Exercises #1 and #5.
 * - `/hardened`: serves complete defensive HTTP headers (HSTS, CSP, XFO, XCTO, Referrer, Permissions).
 * - `/admin`: HTTP Basic Auth demo accepting `admin:admin` (Exercise #3).
 */
@Singleton
class LocalPracticeServer @Inject constructor() {

  private val lock = Any()
  private var serverSocket: ServerSocket? = null
  private var acceptThread: Thread? = null
  private val workerPool = Executors.newCachedThreadPool()

  private val _state = MutableStateFlow(LocalPracticeServerState())
  val state: StateFlow<LocalPracticeServerState> = _state.asStateFlow()

  fun start(): LocalPracticeServerState {
    synchronized(lock) {
      if (_state.value.running && serverSocket != null && serverSocket?.isClosed == false) {
        return _state.value
      }
      val loopback = InetAddress.getByName("127.0.0.1")
      val socket =
        runCatching { ServerSocket(PREFERRED_PORT, 16, loopback) }
          .getOrElse { ServerSocket(0, 16, loopback) }

      val boundPort = socket.localPort
      serverSocket = socket

      val nextState =
        LocalPracticeServerState(
          running = true,
          port = boundPort,
          baseUrl = "http://127.0.0.1:$boundPort",
        )
      _state.value = nextState

      val thread =
        Thread(
          {
            while (!socket.isClosed) {
              try {
                val client = socket.accept()
                workerPool.execute { handleClient(client) }
              } catch (_: Exception) {
                if (socket.isClosed) break
              }
            }
          },
          "GunzRadar-LoopbackLabServer",
        ).apply { isDaemon = true }
      acceptThread = thread
      thread.start()
      return nextState
    }
  }

  fun stop(): LocalPracticeServerState {
    synchronized(lock) {
      runCatching { serverSocket?.close() }
      serverSocket = null
      acceptThread?.interrupt()
      acceptThread = null
      val stopped = LocalPracticeServerState(running = false, port = 0, baseUrl = "")
      _state.value = stopped
      return stopped
    }
  }

  private fun handleClient(client: Socket) {
    try {
      client.soTimeout = 3000
      val reader = BufferedReader(InputStreamReader(client.getInputStream()))
      val requestLine = reader.readLine() ?: return
      val headers = mutableMapOf<String, String>()
      while (true) {
        val line = reader.readLine() ?: break
        if (line.isBlank()) break
        val idx = line.indexOf(':')
        if (idx > 0) {
          val k = line.substring(0, idx).trim().lowercase()
          val v = line.substring(idx + 1).trim()
          headers[k] = v
        }
      }

      val parts = requestLine.split(' ')
      val method = parts.getOrNull(0)?.uppercase() ?: "GET"
      val rawPath = parts.getOrNull(1) ?: "/"
      val path = rawPath.substringBefore('?')

      val out = client.getOutputStream()
      when {
        path == "/admin" -> handleAdminAuth(method, headers["authorization"], out)
        path == "/hardened" -> handleHardened(method, out)
        else -> handleMissingHeaders(method, out)
      }
      out.flush()
    } catch (_: Exception) {
      // ignore closed client socket
    } finally {
      runCatching { client.close() }
    }
  }

  private fun handleMissingHeaders(method: String, out: OutputStream) {
    val body =
      """
      <!doctype html>
      <html>
      <head><title>GunzRadar Lab Sandbox - Missing Headers</title></head>
      <body>
        <h1>GunzRadar Local Lab Sandbox (127.0.0.1)</h1>
        <p>Intentional demo page omitting HTTP defensive headers and advertising legacy Server banner.</p>
      </body>
      </html>
      """.trimIndent()
    val payload = if (method == "HEAD") "" else body
    val response =
      buildString {
        append("HTTP/1.1 200 OK\r\n")
        append("Server: Apache/2.4.49 (Unix) GunzRadar-Lab\r\n")
        append("Content-Type: text/html; charset=utf-8\r\n")
        append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
        append("Connection: close\r\n\r\n")
        append(payload)
      }
    out.write(response.toByteArray(Charsets.UTF_8))
  }

  private fun handleHardened(method: String, out: OutputStream) {
    val body =
      """
      <!doctype html>
      <html><head><title>Hardened Reference</title></head>
      <body><h1>Hardened Reference Endpoint</h1></body></html>
      """.trimIndent()
    val payload = if (method == "HEAD") "" else body
    val response =
      buildString {
        append("HTTP/1.1 200 OK\r\n")
        append("Server: GunzRadar-Hardened\r\n")
        append("Strict-Transport-Security: max-age=31536000; includeSubDomains\r\n")
        append("Content-Security-Policy: default-src 'self'\r\n")
        append("X-Frame-Options: DENY\r\n")
        append("X-Content-Type-Options: nosniff\r\n")
        append("Referrer-Policy: strict-origin-when-cross-origin\r\n")
        append("Permissions-Policy: camera=(), microphone=(), geolocation=()\r\n")
        append("Content-Type: text/html; charset=utf-8\r\n")
        append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
        append("Connection: close\r\n\r\n")
        append(payload)
      }
    out.write(response.toByteArray(Charsets.UTF_8))
  }

  private fun handleAdminAuth(method: String, authHeader: String?, out: OutputStream) {
    val expectedToken = Base64.getEncoder().encodeToString("admin:admin".toByteArray(Charsets.UTF_8))
    val provided = authHeader?.removePrefix("Basic ")?.trim()
    if (provided == expectedToken) {
      val body = "GunzRadar Lab Demo: Default credential (admin/admin) accepted — CHANGE IMMEDIATELY on real routers!"
      val payload = if (method == "HEAD") "" else body
      val response =
        buildString {
          append("HTTP/1.1 200 OK\r\n")
          append("Server: Apache/2.4.49 (Unix) GunzRadar-Lab\r\n")
          append("Content-Type: text/plain; charset=utf-8\r\n")
          append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
          append("Connection: close\r\n\r\n")
          append(payload)
        }
      out.write(response.toByteArray(Charsets.UTF_8))
    } else {
      val body = "Unauthorized"
      val payload = if (method == "HEAD") "" else body
      val response =
        buildString {
          append("HTTP/1.1 401 Unauthorized\r\n")
          append("WWW-Authenticate: Basic realm=\"GunzRadar-Lab-Router\"\r\n")
          append("Server: Apache/2.4.49 (Unix) GunzRadar-Lab\r\n")
          append("Content-Type: text/plain; charset=utf-8\r\n")
          append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
          append("Connection: close\r\n\r\n")
          append(payload)
        }
      out.write(response.toByteArray(Charsets.UTF_8))
    }
  }

  companion object {
    const val PREFERRED_PORT = 18080
  }
}
