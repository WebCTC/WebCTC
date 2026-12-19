package org.webctc.adapter.rtm

import jp.ngt.rtm.electric.TileEntitySignal
import jp.ngt.rtm.rail.TileEntityLargeRailCore
import jp.ngt.rtm.rail.TileEntityLargeRailSwitchCore
import net.minecraft.world.World
import org.webctc.common.types.PosInt

internal fun setRtmRailSignal(world: World, positions: Set<PosInt>, level: Int) {
    positions.map { world.getTileEntity(it.x, it.y, it.z) }
        .filterIsInstance<TileEntityLargeRailCore>()
        .forEach { it.signal = level }
}

internal fun updateRtmSignalDisplays(world: World, positions: Set<PosInt>, level: Int) {
    positions.map { world.getTileEntity(it.x, it.y, it.z) }
        .filterIsInstance<TileEntitySignal>()
        .filter { it.signalLevel != level }
        .forEach { it.setElectricity(it.xCoord, it.yCoord, it.zCoord, level) }
}

internal fun refreshRtmSwitch(core: TileEntityLargeRailCore) {
    if (core is TileEntityLargeRailSwitchCore) core.switch.onBlockChanged(core.worldObj)
}
