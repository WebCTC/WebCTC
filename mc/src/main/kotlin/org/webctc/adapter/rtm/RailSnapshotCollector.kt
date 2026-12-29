package org.webctc.adapter.rtm

import jp.ngt.rtm.rail.TileEntityLargeRailBase
import jp.ngt.rtm.rail.TileEntityLargeRailCore
import jp.ngt.rtm.rail.TileEntityLargeRailSwitchCore
import jp.ngt.rtm.rail.util.RailMap
import jp.ngt.rtm.rail.util.RailMapSwitch
import jp.ngt.rtm.rail.util.RailPosition
import net.minecraft.tileentity.TileEntity
import net.minecraft.util.MathHelper
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.*
import org.webctc.common.types.toPosInt
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles

private fun takeRailSnapshot(core: TileEntityLargeRailCore): LargeRailData {
    return LargeRailData(
        core.startPoint.toPosInt(),
        core.isTrainOnRail,
        snapshotRailMaps(core),
        core.isTurning()
    )
}

private fun TileEntityLargeRailCore.isTurning(): Boolean {
    return (this as? TileEntityLargeRailSwitchCore)?.switch?.points?.any {
        !(it.movement == 0.toFloat() && !it.rpRoot.checkRSInput(this.worldObj) ||
                it.movement == 1.toFloat() && it.rpRoot.checkRSInput(this.worldObj))
    } == true
}

private fun snapshotRailMaps(core: TileEntityLargeRailCore): List<IRailMapData> {
    // RTM refreshes switch branches before providing the current maps.
    refreshRtmSwitch(core)
    return core.allRailMaps.map { it.toData() }
}

private val isOpenGetter: MethodHandle = RailMapSwitch::class.java
    .getDeclaredField("isOpen")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

private fun RailMap.toData(): IRailMapData {
    return if (this is RailMapSwitch) this.toData()
    else RailMapData(
        this.startRP.toDataClass(),
        this.endRP.toDataClass(),
        this.length,
        NeighborPos(
            this.startRP.getNeighborPosData(),
            this.endRP.getNeighborPosData()
        ),
    )
}

private fun RailMapSwitch.toData(): IRailMapData {
    return RailMapSwitchData(
        this.startRP.toDataClass(),
        this.endRP.toDataClass(),
        this.length,
        NeighborPos(
            this.startRP.getNeighborPosData(),
            this.endRP.getNeighborPosData()
        ),
        !isOpenGetter.invoke(this).toString().toBoolean()
    )
}

private fun RailPosition.getNeighborPosData(): PosInt {
    return PosInt(
        MathHelper.floor_double(this.posX + RailPosition.REVISION[this.direction.toInt()][0]),
        this.blockY,
        MathHelper.floor_double(this.posZ + RailPosition.REVISION[this.direction.toInt()][1])
    )
}

private fun RailPosition.toDataClass(): WebCTCRailPosition {
    return WebCTCRailPosition(
        this.blockX,
        this.blockY,
        this.blockZ,
        this.switchType,
        this.direction,
        this.height,
        this.posX,
        this.posY,
        this.posZ
    )
}

internal fun readRailSnapshot(tile: TileEntity?): LargeRailData? = (tile as? TileEntityLargeRailCore)?.let(::takeRailSnapshot)

internal fun TileEntity?.rtmRailCorePosition(): PosInt? =
    (this as? TileEntityLargeRailBase)?.let {
        val core = it.railCore
        PosInt(core.xCoord, core.yCoord, core.zCoord)
    }

internal fun TileEntity?.isRtmRailTurning(): Boolean = (this as? TileEntityLargeRailSwitchCore)?.isTurning() == true

internal fun collectRailSnapshots(tiles: List<*>): Map<PosInt, LargeRailData> =
    tiles.filterIsInstance<TileEntityLargeRailCore>().associate { PosInt(it.xCoord, it.yCoord, it.zCoord) to takeRailSnapshot(it) }

internal fun List<*>.hasTrainOnRtmRail(positions: Set<PosInt>): Boolean =
    filterIsInstance<TileEntityLargeRailCore>().any { PosInt(it.xCoord, it.yCoord, it.zCoord) in positions && it.isTrainOnRail }
