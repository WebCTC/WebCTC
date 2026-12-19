package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.server.websocket.WebSocketServerSession
import org.webctc.domain.PositionTool
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

@Singleton
internal class LegacyPositionSockets {
    private val logger = org.slf4j.LoggerFactory.getLogger(LegacyPositionSockets::class.java)
    private val blockConnections: MutableMap<Uuid, Connection> = ConcurrentHashMap()
    private val signalConnections: MutableMap<Uuid, Connection> = ConcurrentHashMap()

    fun connection(player: Uuid, tool: PositionTool) = connections(tool)[player]

    private fun connections(tool: PositionTool) = when (tool) {
        PositionTool.BLOCK -> blockConnections
        PositionTool.SIGNAL -> signalConnections
    }

    suspend fun run(
        session: WebSocketServerSession,
        preparePositionTool: suspend (Uuid, PositionTool) -> Boolean,
        player: Uuid,
        tool: PositionTool,
    ) {
        val connections = connections(tool)
        val connection = Connection(session)
        try {
            if (preparePositionTool(player, tool)) {
                connections[player] = connection
                for (frame in session.incoming) {
                }
            }
        } catch (e: Exception) {
            logger.warn("Legacy position selection ended", e)
        } finally {
            connections.remove(player, connection)
        }
    }
}
