package org.webctc.application.service

import org.koin.core.annotation.Singleton
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateSubscription
import org.webctc.application.port.StateFeed
import org.webctc.domain.StateStream
import org.webctc.domain.stateBatches
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.common.types.trains.FormationState
import kotlin.uuid.Uuid

@Singleton(binds = [StateFeed::class])
internal class WorldStateStreams : StateFeed {
    val railStateStream = StateStream<PosInt, LargeRailData>()
    val railGroupStateStream = StateStream<Uuid, RailGroupState>()
    val signalStateStream = StateStream<PosInt, SignalData>()
    val formationStateStream = StateStream<Long, FormationState>()
    val teConRuntimeStream = StateStream<Uuid, TeConRuntimeState>()

    override fun rails(request: StateSubscription<PosInt>) = stateBatches(railStateStream, request)
    override fun signals(request: StateSubscription<PosInt>) = stateBatches(signalStateStream, request)
    override fun railGroups(request: StateSubscription<Uuid>) = stateBatches(railGroupStateStream, request)
    override fun formations(request: StateSubscription<Long>) = stateBatches(formationStateStream, request)
    override fun teConRuntime(request: StateSubscription<Uuid>) = stateBatches(teConRuntimeStream, request)

    fun close() {
        railStateStream.reset(emptyMap())
        railGroupStateStream.reset(emptyMap())
        signalStateStream.reset(emptyMap())
        formationStateStream.reset(emptyMap())
        teConRuntimeStream.reset(emptyMap())
    }
}
