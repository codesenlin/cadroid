package com.xero.ca.script

import com.google.gson.JsonObject
import com.xero.mcpews.MCClient
import com.xero.mcpews.MCCommandTimeoutListener
import com.xero.mcpews.MCEventReceiver
import com.xero.mcpews.MCListener
import com.xero.mcpews.MCListenerFactory
import com.xero.mcpews.MCResponseReceiver
import com.xero.mcpews.WSServer
import com.xero.mcpews.command.Command
import com.xero.mcpews.command.Origin
import com.xero.mcpews.event.Event
import com.xero.mcpews.event.EventType
import org.java_websocket.WebSocket

import java.net.BindException
import java.net.InetSocketAddress

/**
 * 把 PEWSServer 的 WSServer / MCClient API 适配成 CA 的 WSServer 可消费的形式。
 *
 * CA 侧仍然负责 UI、事件分发和控制台；协议解析、订阅、命令请求和响应匹配
 * 交给 PEWSServer。
 */
@ScriptObject
class PewsWebSocketBridge(port: Int, delegate: Listener?) {

    @ScriptObject
    interface Listener {
        fun onStart()
        fun onOpen(address: String)
        fun onClose()
        fun onEvent(json: String)
        fun onResponse(callbackId: Int, json: String)
        fun onError(message: String, bindFailure: Boolean)
    }

    private val listener: Listener =
        requireNotNull(delegate) { "Listener can't be null" }

    @Volatile
    private var active: MCClient? = null

    @Volatile
    private var activeAddress: String = ""

    private val factory = object : MCListenerFactory() {
        override fun create(conn: WebSocket): MCListener = createListener(conn)
    }

    private val server: WSServer = object : WSServer(InetSocketAddress(port), factory) {
        override fun onStart() {
            super.onStart()
            listener.onStart()
        }

        override fun onError(conn: WebSocket?, ex: Exception) {
            if (conn == null) {
                listener.onError(ex.message ?: ex.javaClass.simpleName, ex is BindException)
            } else {
                super.onError(conn, ex)
            }
        }
    }

    private fun createListener(conn: WebSocket): MCListener = object : MCListener {
        override fun onCreate(client: MCClient) {
            active = client
            activeAddress = conn.remoteSocketAddress?.toString() ?: ""
            listener.onOpen(activeAddress)
        }

        override fun onDestroy(client: MCClient) {
            if (active === client) {
                active = null
                activeAddress = ""
            }
            listener.onClose()
        }

        override fun onError(client: MCClient, error: com.xero.mcpews.MCError) {
            listener.onError(error.statusMessage ?: "PEWSServer error", false)
        }

        override fun onException(client: MCClient, ex: Exception) {
            listener.onError(ex.message ?: ex.javaClass.simpleName, ex is BindException)
        }
    }

    fun start() {
        server.start()
    }

    fun stop() {
        try {
            server.stop()
        } catch (_: Exception) {
        }
        active = null
        activeAddress = ""
    }

    fun setConnectionLostTimeout(value: Int) {
        server.setConnectionLostTimeout(value)
    }

    fun setTcpNoDelay(value: Boolean) {
        server.setTcpNoDelay(value)
    }

    fun isConnected(): Boolean = active?.isAvailable() == true

    fun getRemoteAddress(): String = activeAddress

    fun closeConnection() {
        try {
            active?.destroy()
        } catch (_: Exception) {
        }
    }

    fun subscribeEvent(name: String): Boolean {
        val client = active ?: return false
        return try {
            val type = EventType.fromId(name)
            if (type != null) {
                client.registerReceiver(type, object : MCEventReceiver<Event> {
                    override fun onReceiveEvent(client: MCClient, event: Event) {
                        emitEvent(event)
                    }
                })
            } else {
                // 未知 EventType 走 Raw：PEWSServer 会保留 properties/measurements。
                client.registerReceiver(name, object : MCEventReceiver<Event.Raw> {
                    override fun onReceiveEvent(client: MCClient, event: Event.Raw) {
                        emitEvent(event)
                    }
                })
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun unsubscribeEvent(name: String): Boolean {
        val client = active ?: return false
        return try {
            val type = EventType.fromId(name)
            if (type != null) client.unregisterReceiver(type) else client.unregisterReceiver(name)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 发送一条 Minecraft 命令，callbackId 由 CA 侧分配。
     * 返回 false 表示没有连接或发送失败。
     */
    fun sendCommand(command: String, callbackId: Int): Boolean {
        val client = active ?: return false
        if (command == "closewebsocket" || command == "/closewebsocket") {
            closeConnection()
            return true
        }
        val normalized = command.removePrefix("/")
        return try {
            val cmd = Command.StringCommand.create(normalized)
                .responseTo(object : MCResponseReceiver<Command.StringResponse> {
                    override fun onReceiveResponse(client: MCClient, response: Command.StringResponse) {
                        val json = response.json?.toString() ?: "{}"
                        listener.onResponse(callbackId, json)
                    }
                })
                .onTimeout(object : MCCommandTimeoutListener {
                    override fun onCommandTimeout(client: MCClient, command: Command) {
                        listener.onResponse(
                            callbackId,
                            "{\"body\":{\"statusCode\":-1,\"statusMessage\":\"Command timed out\"}}"
                        )
                    }
                })
            client.sendCommand(Origin.PLAYER, cmd)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun emitEvent(event: Event) {
        val body = JsonObject()
        val name: String
        val properties = if (event is Event.Raw) {
            name = event.eventName
            event.properties
        } else {
            name = event.type?.id ?: ""
            MCClient.gson.toJsonTree(event)
        }
        body.addProperty("eventName", name)
        if (properties != null) body.add("properties", properties)
        event.measurements?.let { body.add("measurements", it) }
        val root = JsonObject()
        root.add("body", body)
        listener.onEvent(MCClient.gson.toJson(root))
    }
}
