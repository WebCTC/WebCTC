package org.webctc.stream

import kotlinx.serialization.Serializable
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateBatch
import org.webctc.common.types.StateEntry
import org.webctc.common.types.rail.*

@Serializable
internal data class GraphRail(val pos: PosInt, val isTrainOnRail: Boolean, val railMaps: List<GraphRailMap>, val turning: Boolean) {
    fun toDomain() = LargeRailData(pos, isTrainOnRail, railMaps.map { it.toDomain() }, turning)
}

@Serializable
internal data class GraphRailMap(
    val startRP: WebCTCRailPosition,
    val endRP: WebCTCRailPosition,
    val length: Double,
    val neighborPos: NeighborPos,
    val isNotActive: Boolean?,
) {
    fun toDomain(): IRailMapData = isNotActive?.let { RailMapSwitchData(startRP, endRP, length, neighborPos, it) }
        ?: RailMapData(startRP, endRP, length, neighborPos)
}

internal fun StateBatch<PosInt, GraphRail>.toDomainRails() =
    StateBatch(epoch, snapshot, entries.map { StateEntry(it.key, it.seq, it.value?.toDomain()) })
