package org.webctc.application.port

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.trains.FormationState

internal interface WorldStateSource {
    fun formations(): Map<Long, FormationState>?
    fun refreshRails(publish: (Map<PosInt, LargeRailData>, List<LargeRailData>) -> Unit)
    fun refreshSignals(): Map<PosInt, SignalData>?
}
