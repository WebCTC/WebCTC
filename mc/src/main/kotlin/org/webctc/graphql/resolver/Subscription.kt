package org.webctc.graphql.resolver

import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.execution.annotation.GraphQLSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.webctc.common.types.PositionSelectionRequest
import org.webctc.graphql.input.PositionSubscription
import org.webctc.graphql.input.toRequest
import org.webctc.graphql.scalar.GraphId
import org.webctc.graphql.type.ControlCarState
import org.webctc.graphql.type.FormationState
import org.webctc.graphql.type.FormationStateBatch
import org.webctc.graphql.type.FormationStateEntry
import org.webctc.graphql.type.FormationSubscription
import org.webctc.graphql.type.PositionSelectionBatch
import org.webctc.graphql.type.PositionSelectionEntry
import org.webctc.graphql.type.RailGroupState
import org.webctc.graphql.type.RailGroupStateBatch
import org.webctc.graphql.type.RailGroupStateEntry
import org.webctc.graphql.type.RailGroupSubscription
import org.webctc.graphql.type.RailState
import org.webctc.graphql.type.RailStateBatch
import org.webctc.graphql.type.RailStateEntry
import org.webctc.graphql.type.SignalState
import org.webctc.graphql.type.SignalStateBatch
import org.webctc.graphql.type.SignalStateEntry
import org.webctc.graphql.type.toGraphPosition
import org.webctc.graphql.type.toRequest
import org.webctc.stream.PositionTool
import org.webctc.stream.formationStateStream
import org.webctc.stream.positionSelections
import org.webctc.stream.railGroupStateStream
import org.webctc.stream.railStateStream
import org.webctc.stream.signalStateStream
import org.webctc.stream.stateBatches
import kotlin.uuid.Uuid

@GraphQLSubscription
internal object Subscription {
    fun rails(request: PositionSubscription): Flow<RailStateBatch> =
        stateBatches(railStateStream, request.toRequest()).map { batch ->
            RailStateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
                RailStateEntry(entry.key.toGraphPosition(), entry.seq, entry.value?.let {
                    RailState(it.pos.toGraphPosition(), it.isTrainOnRail, it.railMaps, it.turning)
                })
            })
        }

    fun signals(request: PositionSubscription): Flow<SignalStateBatch> =
        stateBatches(signalStateStream, request.toRequest()).map { batch ->
            SignalStateBatch(batch.epoch, batch.snapshot, batch.entries.map {
                SignalStateEntry(it.key.toGraphPosition(), it.seq, it.value?.let(::SignalState))
            })
        }

    fun formations(request: FormationSubscription): Flow<FormationStateBatch> =
        stateBatches(formationStateStream, request.toRequest()).map { batch ->
            FormationStateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
                FormationStateEntry(entry.key, entry.seq, entry.value?.let {
                    FormationState(it.id, it.carCount, it.driver, it.speed.toDouble(), it.controlCar?.let { car ->
                        ControlCarState(car.pos.toGraphPosition(), car.name, car.driver, car.doorOpen)
                    })
                })
            })
        }

    fun railGroups(request: RailGroupSubscription): Flow<RailGroupStateBatch> =
        stateBatches(railGroupStateStream, request.toRequest()).map { batch ->
            RailGroupStateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
                RailGroupStateEntry(entry.key.toString(), entry.seq, entry.value?.let {
                    RailGroupState(it.uuid.toString(), it.locked, it.reserved, it.trainOnRail, it.trainName)
                })
            })
        }

    fun positions(request: PositionSubscription, target: GraphId, tool: PositionTool, context: ExecutionContext): Flow<PositionSelectionBatch> {
        val player = context.requirePlayer()
        val state = request.toRequest().copy(keys = null)
        val selectionRequest = PositionSelectionRequest(Uuid.parse(target), state)
        return flow {
            val selection = positionSelections.open(player, tool, selectionRequest) { false }
                ?: error("Start the position selection first")
            try {
                emitAll(stateBatches(selection.stream, state).map { batch ->
                    PositionSelectionBatch(batch.epoch, batch.snapshot, batch.entries.map {
                        PositionSelectionEntry(it.key.toGraphPosition(), it.seq, it.value)
                    })
                })
            } finally {
                positionSelections.close(selection)
            }
        }
    }
}
