package org.webctc.adapter.rtm

import net.minecraft.server.MinecraftServer
import org.koin.core.annotation.Singleton
import org.webctc.application.port.RedstoneBlocks
import org.webctc.application.port.WorldSnapshotCache
import org.webctc.application.port.RailGroupWorld
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.RailMapSwitchData

@Singleton(binds = [RailGroupWorld::class])
internal class RtmRailGroupWorld(
    private val redstone: RedstoneBlocks,
    private val cache: WorldSnapshotCache,
) : RailGroupWorld {
    private val world get() = MinecraftServer.getServer().entityWorld

    override fun isOccupied(positions: Set<PosInt>) =
        positions.any { cache.rails()[it]?.isTrainOnRail == true }

    override fun isOccupiedInWorld(positions: Set<PosInt>) =
        world.loadedTileEntityList.hasTrainOnRtmRail(positions)

    override fun hasSwitch(positions: Set<PosInt>) =
        positions.any { pos -> cache.rails()[pos]?.railMaps?.any { it is RailMapSwitchData } == true }

    override fun isTurning(positions: Set<PosInt>) =
        positions.any { cache.rails()[it]?.turning == true }

    override fun trainName(positions: Set<PosInt>) = readTrainName(positions)

    override fun setRailSignal(positions: Set<PosInt>, level: Int) = setRtmRailSignal(world, positions, level)

    override fun updateSignalDisplays(positions: Set<PosInt>, level: Int) = updateRtmSignalDisplays(world, positions, level)

    override fun set(positions: Set<PosInt>, powered: Boolean) = redstone.set(positions, powered)

    override fun refreshSwitchInputs(positions: Set<PosInt>) = redstone.refreshInputs(positions)

    fun isTurningAt(server: MinecraftServer, x: Int, y: Int, z: Int): Boolean =
        server.entityWorld.getTileEntity(x, y, z).isRtmRailTurning()
}
