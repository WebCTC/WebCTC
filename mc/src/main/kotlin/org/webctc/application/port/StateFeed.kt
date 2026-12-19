package org.webctc.application.port

import kotlinx.coroutines.flow.Flow
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateBatch
import org.webctc.common.types.StateSubscription
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.common.types.trains.FormationState
import kotlin.uuid.Uuid

internal interface StateFeed {
    fun rails(request: StateSubscription<PosInt>): Flow<StateBatch<PosInt, LargeRailData>>
    fun signals(request: StateSubscription<PosInt>): Flow<StateBatch<PosInt, SignalData>>
    fun railGroups(request: StateSubscription<Uuid>): Flow<StateBatch<Uuid, RailGroupState>>
    fun formations(request: StateSubscription<Long>): Flow<StateBatch<Long, FormationState>>
    fun teConRuntime(request: StateSubscription<Uuid>): Flow<StateBatch<Uuid, TeConRuntimeState>>
}
