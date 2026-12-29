package org.webctc.application.port

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.domain.PositionTool
import kotlin.uuid.Uuid

internal interface WorldUpdateListener {
    fun rails(diff: List<LargeRailData>)
    fun signals()
    fun railGroups(states: Map<Uuid, RailGroupState>)
    fun position(player: Uuid, tool: PositionTool, position: PosInt, sent: () -> Unit): Boolean
}
