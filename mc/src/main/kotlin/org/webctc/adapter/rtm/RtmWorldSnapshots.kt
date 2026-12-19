package org.webctc.adapter.rtm

import net.minecraft.world.World
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData

internal fun collectCurrentRails(world: World, previous: Map<PosInt, LargeRailData>): Map<PosInt, LargeRailData> {
    val current = previous.filter { !world.getChunkFromBlockCoords(it.key.x, it.key.z).isChunkLoaded }.toMutableMap()
    current.forEach { (pos, rail) ->
        if (rail.isTrainOnRail && !world.getChunkFromBlockCoords(pos.x, pos.z).isChunkLoaded) {
            world.chunkProvider.loadChunk(pos.x / 16, pos.z / 16)
        }
    }
    current.putAll(collectRailSnapshots(world.loadedTileEntityList.toMutableList()))
    return current
}

internal fun collectCurrentSignals(world: World, previous: Map<PosInt, SignalData>): Map<PosInt, SignalData> {
    val current = previous.filter {
        !world.getChunkFromBlockCoords(it.key.x, it.key.z).isChunkLoaded
                || world.getBlock(it.key.x, it.key.y, it.key.z).isRtmSignalBlock()
    }.toMutableMap()
    current.putAll(world.loadedTileEntityList.toMutableList().rtmSignalSnapshots())
    return current
}
