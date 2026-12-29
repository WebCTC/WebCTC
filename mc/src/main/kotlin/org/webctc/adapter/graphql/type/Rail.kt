package org.webctc.adapter.graphql.type

import org.webctc.common.types.rail.IRailMapData
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.rail.RailMapSwitchData
import org.webctc.common.types.rail.WebCTCRailPosition
import org.webctc.adapter.graphql.scalar.GraphLong

internal class RailState(private val rail: LargeRailData) {
    val pos get() = rail.pos.toGraphPosition()
    val isTrainOnRail get() = rail.isTrainOnRail
    val railMaps get() = rail.railMaps.map(::RailMap)
    val turning get() = rail.turning
}

internal class RailMap(private val railMap: IRailMapData) {
    val startRP get() = RailPosition(railMap.startRP)
    val endRP get() = RailPosition(railMap.endRP)
    val length get() = railMap.length
    val neighborPos get() = RailNeighbors(railMap.neighborPos.startRP.toGraphPosition(), railMap.neighborPos.endRP.toGraphPosition())
    // A non-null value identifies a switch map, including when the switch is active.
    val isNotActive get() = (railMap as? RailMapSwitchData)?.isNotActive
}

internal class RailPosition(private val point: WebCTCRailPosition) {
    val blockX get() = point.blockX
    val blockY get() = point.blockY
    val blockZ get() = point.blockZ
    val switchType get() = point.switchType.toInt()
    val direction get() = point.direction.toInt()
    val height get() = point.height.toInt()
    val posX get() = point.posX
    val posY get() = point.posY
    val posZ get() = point.posZ
}

internal data class RailNeighbors(val startRP: Position, val endRP: Position)

internal data class RailStateEntry(val key: Position, val seq: GraphLong, val value: RailState?)

internal data class RailStateBatch(val epoch: String, val snapshot: Boolean, val entries: List<RailStateEntry>)

internal data class RailStateFrame(
    val epoch: String,
    val snapshotOffset: Int?,
    val snapshotComplete: Boolean,
    val entries: List<RailStateEntry>,
)
