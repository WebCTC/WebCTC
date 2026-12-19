package org.webctc.adapter.legacy

import io.ktor.server.websocket.WebSocketServerSession
import java.util.concurrent.atomic.AtomicInteger

class Connection(val session: WebSocketServerSession) {
    companion object {
        var lastId = AtomicInteger(0)
    }

    val name = "user${lastId.getAndIncrement()}"
}
