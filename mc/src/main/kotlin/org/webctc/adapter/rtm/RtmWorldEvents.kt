package org.webctc.adapter.rtm

import net.minecraft.block.Block
import net.minecraft.server.MinecraftServer
import net.minecraft.tileentity.TileEntity
import org.webctc.adapter.minecraft.WorldEventSource
import org.webctc.application.port.WorldStateSource
import org.webctc.application.port.WorldSnapshotCache
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData

internal class RtmWorldEvents(
    private val server: MinecraftServer,
    private val cache: WorldSnapshotCache,
) : WorldEventSource, WorldStateSource {
    override fun acceptsSignal(block: Block) = block.isRtmPositionSignal()
    override fun railCorePosition(tile: TileEntity?) = tile.rtmRailCorePosition()
    override fun formations() = readFormationStates(server::logWarning)

    override fun refreshRails(publish: (Map<PosInt, LargeRailData>, List<LargeRailData>) -> Unit) {
        try {
            val previous = cache.rails()
            val current = collectCurrentRails(server.entityWorld, previous)
            val diff = current.filter { (pos, rail) -> previous[pos] != rail }.values.toList()
            publish(current, diff)
            if (diff.isNotEmpty() || previous.keys.any { it !in current }) {
                cache.replaceRails(current)
            }
        } catch (failure: Exception) {
            server.logWarning(failure.message)
        }
    }

    override fun refreshSignals(): Map<PosInt, SignalData>? = try {
        collectCurrentSignals(server.entityWorld, cache.signals()).also(cache::replaceSignals)
    } catch (failure: Exception) {
        failure.printStackTrace()
        null
    }
}
