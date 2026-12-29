package org.webctc.application.port

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData

internal interface WorldSnapshotCache {
    fun rails(): Map<PosInt, LargeRailData>
    fun signals(): Map<PosInt, SignalData>
    fun replaceRails(snapshot: Map<PosInt, LargeRailData>)
    fun replaceSignals(snapshot: Map<PosInt, SignalData>)
}
