package org.webctc.adapter.graphql.resolver

import org.koin.core.annotation.Singleton
import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.apollo.api.Optional
import com.apollographql.execution.annotation.GraphQLSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.webctc.common.types.PositionSelectionRequest
import org.webctc.adapter.graphql.input.PositionSubscription
import org.webctc.adapter.graphql.input.toRequest
import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.scalar.GraphLong
import org.webctc.adapter.graphql.type.TeConRuntimeBatch
import org.webctc.adapter.graphql.type.ControlCarState
import org.webctc.adapter.graphql.type.FormationState
import org.webctc.adapter.graphql.type.FormationStateBatch
import org.webctc.adapter.graphql.type.FormationStateEntry
import org.webctc.adapter.graphql.type.FormationSubscription
import org.webctc.adapter.graphql.type.PositionSelectionBatch
import org.webctc.adapter.graphql.type.PositionSelectionEntry
import org.webctc.adapter.graphql.type.RailGroupState
import org.webctc.adapter.graphql.type.RailGroupStateBatch
import org.webctc.adapter.graphql.type.RailGroupStateEntry
import org.webctc.adapter.graphql.type.RailGroupSubscription
import org.webctc.adapter.graphql.type.RailState
import org.webctc.adapter.graphql.type.RailStateBatch
import org.webctc.adapter.graphql.type.RailStateEntry
import org.webctc.adapter.graphql.type.RailStateFrame
import org.webctc.adapter.graphql.type.SignalState
import org.webctc.adapter.graphql.type.SignalStateBatch
import org.webctc.adapter.graphql.type.SignalStateEntry
import org.webctc.adapter.graphql.type.toGraphPosition
import org.webctc.adapter.graphql.type.toRequest
import org.webctc.domain.PositionTool
import org.webctc.application.service.PositionSelectionService
import org.webctc.application.port.StateFeed
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateEntry
import org.webctc.common.types.rail.LargeRailData
import kotlin.uuid.Uuid

private const val RAILS_PER_FRAME = 256

private fun StateEntry<PosInt, LargeRailData>.toGraphRailEntry() =
    RailStateEntry(key.toGraphPosition(), seq, value?.let(::RailState))

@GraphQLSubscription
@Singleton
internal class Subscription(
    private val positions: PositionSelectionService,
    private val streams: StateFeed,
) {
    fun rails(request: PositionSubscription): Flow<RailStateBatch> =
        streams.rails(request.toRequest()).map { batch ->
            RailStateBatch(batch.epoch, batch.snapshot, batch.entries.map { it.toGraphRailEntry() })
        }

    fun railFrames(request: PositionSubscription): Flow<RailStateFrame> = flow {
        streams.rails(request.toRequest()).collect { batch ->
            // StateFeed captures one snapshot and subscribes to live updates atomically.
            // Slice that captured batch after leaving the stream lock, before GraphQL serialization.
            var offset = 0
            do {
                val end = offset + minOf(RAILS_PER_FRAME, batch.entries.size - offset)
                emit(RailStateFrame(
                    batch.epoch,
                    offset.takeIf { batch.snapshot },
                    batch.snapshot && end == batch.entries.size,
                    batch.entries.subList(offset, end).map { it.toGraphRailEntry() },
                ))
                offset = end
            } while (offset < batch.entries.size)
        }
    }

    fun signals(request: PositionSubscription): Flow<SignalStateBatch> =
        streams.signals(request.toRequest()).map { batch ->
            SignalStateBatch(batch.epoch, batch.snapshot, batch.entries.map {
                SignalStateEntry(it.key.toGraphPosition(), it.seq, it.value?.let(::SignalState))
            })
        }

    fun formations(request: FormationSubscription): Flow<FormationStateBatch> =
        streams.formations(request.toRequest()).map { batch ->
            FormationStateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
                FormationStateEntry(entry.key, entry.seq, entry.value?.let {
                    FormationState(it.id, it.carCount, it.driver, it.speed.toDouble(), it.controlCar?.let { car ->
                        ControlCarState(car.pos.toGraphPosition(), car.name, car.driver, car.doorOpen)
                    })
                })
            })
        }

    fun railGroups(request: RailGroupSubscription): Flow<RailGroupStateBatch> =
        streams.railGroups(request.toRequest()).map { batch ->
            RailGroupStateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
                RailGroupStateEntry(entry.key.toString(), entry.seq, entry.value?.let {
                    RailGroupState(it.uuid.toString(), it.locked, it.reserved, it.trainOnRail, it.trainName)
                })
            })
        }

    fun teConRuntime(target: GraphId, epoch: Optional<String?>, seq: Optional<GraphLong?>): Flow<TeConRuntimeBatch> =
        streams.teConRuntimeBatches(target, epoch.getOrNull(), seq.getOrNull())

    fun positions(request: PositionSubscription, target: GraphId, tool: PositionTool, context: ExecutionContext): Flow<PositionSelectionBatch> {
        val player = context.requirePlayer()
        val state = request.toRequest().copy(keys = null)
        val selectionRequest = PositionSelectionRequest(Uuid.parse(target), state)
        return flow {
            emitAll(positions.watch(player, tool, selectionRequest).map { batch ->
                PositionSelectionBatch(batch.epoch, batch.snapshot, batch.entries.map {
                    PositionSelectionEntry(it.key.toGraphPosition(), it.seq, it.value)
                })
            })
        }
    }
}
