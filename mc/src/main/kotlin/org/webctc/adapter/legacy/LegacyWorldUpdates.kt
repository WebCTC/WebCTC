package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.server.websocket.sendSerialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.webctc.application.port.WorldRepository
import org.webctc.application.port.WorldUpdateListener
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.signal.SignalState
import org.webctc.domain.PositionTool
import org.slf4j.LoggerFactory
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

@Singleton(binds = [WorldUpdateListener::class])
internal class LegacyWorldUpdates(
    private val world: WorldRepository,
    private val positions: LegacyPositionSockets,
) : WorldUpdateListener {
    private val logger = LoggerFactory.getLogger(LegacyWorldUpdates::class.java)
    val railConnections = CopyOnWriteArrayList<Connection>()
    val signalConnections = CopyOnWriteArrayList<SignalStateWS>()
    val railGroupConnections = CopyOnWriteArrayList<RailGroupStateWS>()

    override fun rails(diff: List<LargeRailData>) {
        if (diff.isEmpty()) return
        railConnections.forEach { connection ->
            MainScope().launch(Dispatchers.IO) {
                try {
                    connection.session.sendSerialized(diff)
                } catch (failure: Exception) {
                    logger.warn("Legacy rail update failed", failure)
                }
            }
        }
    }

    override fun signals() {
        signalConnections.forEach { entry ->
            entry.send(SignalState(entry.pos, world.signal(entry.pos)?.signalLevel ?: 0))
        }
    }

    override fun railGroups(states: Map<Uuid, RailGroupState>) {
        railGroupConnections.forEach { entry -> entry.send(states[entry.uuid] ?: entry.reader()) }
    }

    override fun position(player: Uuid, tool: PositionTool, position: PosInt, sent: () -> Unit): Boolean {
        val connection = positions.connection(player, tool) ?: return false
        MainScope().launch(Dispatchers.IO) {
            connection.session.sendSerialized(position)
            sent()
        }
        return true
    }
}
