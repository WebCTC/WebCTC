package org.webctc.application.port

import org.webctc.common.types.PosInt

internal fun interface RedstoneOutput {
    fun set(positions: Set<PosInt>, powered: Boolean)
}

internal interface RedstoneBlocks : RedstoneOutput {
    fun refreshInputs(positions: Set<PosInt>)
}

internal interface RailGroupWorld : RedstoneOutput {
    fun isOccupied(positions: Set<PosInt>): Boolean
    fun isOccupiedInWorld(positions: Set<PosInt>): Boolean
    fun hasSwitch(positions: Set<PosInt>): Boolean
    fun isTurning(positions: Set<PosInt>): Boolean
    fun trainName(positions: Set<PosInt>): String
    fun setRailSignal(positions: Set<PosInt>, level: Int)
    fun updateSignalDisplays(positions: Set<PosInt>, level: Int)
    fun refreshSwitchInputs(positions: Set<PosInt>)
}
