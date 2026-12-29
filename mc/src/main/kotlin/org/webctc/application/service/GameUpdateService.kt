package org.webctc.application.service

import org.webctc.application.port.WorldStateSource
import org.webctc.application.port.WorldSnapshotCache
import org.webctc.application.port.WorldUpdateListener
import org.webctc.common.types.PosInt
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.domain.PositionTool
import kotlin.uuid.Uuid

internal class GameUpdateService(
    private val positions: PositionSelectionService,
    private val railGroups: RailGroupRuntimeService,
    private val streams: WorldStateStreams,
    private val tickTeCon: () -> Map<Uuid, TeConRuntimeState>,
    private val legacyUpdates: WorldUpdateListener,
    private val world: WorldStateSource,
) {
    private var tickCount = 0
    private var formationTicks = 0

    fun groupsUsingRail(pos: PosInt) = railGroups.groupsUsingRail(pos)

    fun publishPosition(player: Uuid, tool: PositionTool, pos: PosInt, notify: () -> Unit) {
        val sent = positions.publish(player, tool, pos)
        val deliveredByLegacy = legacyUpdates.position(player, tool, pos, notify)
        if (sent && !deliveredByLegacy) notify()
    }

    fun initialize(cache: WorldSnapshotCache) {
        streams.railStateStream.reset(cache.rails())
        streams.signalStateStream.reset(cache.signals())
        streams.railGroupStateStream.reset(railGroups.snapshot())
        streams.formationStateStream.reset(world.formations().orEmpty())
    }

    fun advanceClock() {
        tickCount++
    }

    fun updateWorld() {
        // Formation state is sampled because the game does not supply change notifications for it.
        if (++formationTicks >= 60) {
            formationTicks = 0
            world.formations()?.let(streams.formationStateStream::publish)
        }
        if (tickCount == 20) {
            world.refreshRails { states, diff ->
                streams.railStateStream.publish(states)
                legacyUpdates.rails(diff)
            }
            world.refreshSignals()?.let(streams.signalStateStream::publish)
            positions.expire()
            railGroups.updateSignalsAndSwitches()
            tickCount = 0
        }
        railGroups.advanceTick()
        streams.teConRuntimeStream.publish(tickTeCon())
        val railGroupStates = railGroups.snapshot()
        streams.railGroupStateStream.publish(railGroupStates)
        legacyUpdates.signals()
        legacyUpdates.railGroups(railGroupStates)
    }
}
