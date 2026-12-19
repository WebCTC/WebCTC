package utils

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.api.Subscription
import com.apollographql.apollo.network.websocket.GraphQLWsProtocol
import com.apollographql.apollo.network.websocket.WebSocketNetworkTransport
import components.map.SignalState
import js.coroutines.awaitCancellation
import kotlinx.browser.window
import kotlinx.coroutines.*
import org.webctc.common.types.*
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.trains.ControlCarState
import org.webctc.common.types.trains.FormationState
import org.webctc.front.graphql.*
import org.webctc.front.graphql.fragment.BlockPosition
import org.webctc.front.graphql.scalar.RailMapAdapter
import org.webctc.front.graphql.type.*
import react.useEffect
import react.useState
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal fun graphClient(endpoint: String): ApolloClient {
    val transport = WebSocketNetworkTransport.Builder()
        .serverUrl(endpoint)
        .wsProtocol(GraphQLWsProtocol())
        .idleTimeout(1.seconds)
        .build()
    return ApolloClient.Builder()
        .networkTransport(transport)
        .subscriptionNetworkTransport(transport)
        .addCustomScalarAdapter(JSON.type, RailMapAdapter)
        .retryOnError(false)
        .build()
}

private val apollo by lazy { graphClient("${window.location.origin}/graphql") }

internal class ApolloStateSource<K, V : Any, D : Subscription.Data>(
    val createOperation: (StateSubscription<K>) -> Subscription<D>,
    val decodeBatch: (D) -> StateBatch<K, V>,
)

internal suspend fun <K, V : Any, D : Subscription.Data> collectApolloState(
    source: ApolloStateSource<K, V, D>,
    request: () -> StateSubscription<K>,
    client: ApolloClient = apollo,
    beforeSubscribe: suspend (ApolloClient) -> Unit = {},
    apply: (StateBatch<K, V>) -> Unit,
) {
    var preparationComplete = false
    while (currentCoroutineContext().isActive) {
        try {
            if (!preparationComplete) {
                beforeSubscribe(client)
                preparationComplete = true
            }
            // Recreate the operation with the last applied cursor after every disconnect.
            val operation = source.createOperation(request())
            client.subscription(operation).toFlow().collect { response ->
                currentCoroutineContext().ensureActive()
                check(response.errors.isNullOrEmpty()) { "GraphQL subscription returned errors" }
                apply(source.decodeBatch(response.dataOrThrow()))
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
        }
        delay(1000.milliseconds)
    }
}

internal fun <K, V : Any, D : Subscription.Data> useStateSubscription(
    source: ApolloStateSource<K, V, D>,
    keys: Set<K>? = null,
): List<V> = useKeyedStateSubscription(source, keys).values.toList()

internal fun <K, V : Any, D : Subscription.Data> useKeyedStateSubscription(
    source: ApolloStateSource<K, V, D>,
    keys: Set<K>?,
): Map<K, V> {
    val key = keys?.map { it.toString() }?.sorted()?.joinToString("|")
    var states by useState(emptyMap<K, V>())
    useEffect(source, key) {
        states = emptyMap()
        if (keys?.isEmpty() == true) return@useEffect
        val applied = AppliedStates<K, V>(keys)
        val job = MainScope().launch {
            collectApolloState(source, applied::subscription) {
                applied.apply(it)
                states = applied.valuesByKey()
            }
        }
        awaitCancellation { job.cancel() }
    }
    return states
}

private fun BlockPosition.toPos() = PosInt(x, y, z)
private fun PosInt.toInput() = PositionInput(x, y, z)

private fun StateSubscription<PosInt>.positionInput() = PositionSubscription(
    keys = Optional.presentIfNotNull(keys?.map { it.toInput() }),
    epoch = Optional.presentIfNotNull(epoch),
    cursors = Optional.present(cursors.map { PositionCursor(it.key.toInput(), it.seq) }),
)

internal val railStatesSource = ApolloStateSource(
    { WatchRailStatesSubscription(it.positionInput()) },
    { data ->
        val batch = data.rails
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
            StateEntry(entry.key.blockPosition.toPos(), entry.seq, entry.value?.let { rail ->
                LargeRailData(
                    rail.pos.blockPosition.toPos(), rail.isTrainOnRail,
                    rail.railMaps,
                    rail.turning,
                )
            })
        })
    },
)

internal val signalStatesSource = ApolloStateSource(
    { WatchSignalStatesSubscription(it.positionInput()) },
    { data ->
        val batch = data.signals
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
            val pos = entry.key.blockPosition.toPos()
            StateEntry(pos, entry.seq, entry.value?.let { signal ->
                SignalState(pos, signal.rotation.toFloat(), signal.signalLevel, signal.blockDirection)
            })
        })
    },
)

internal val teConSignalsSource = ApolloStateSource(
    { WatchTeConSignalsSubscription(it.positionInput()) },
    { data ->
        val batch = data.signals
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map {
            StateEntry(it.key.blockPosition.toPos(), it.seq, it.value?.signalLevel)
        })
    },
)

internal val formationStatesSource = ApolloStateSource(
    { request ->
        WatchFormationStatesSubscription(FormationSubscription(
            keys = Optional.presentIfNotNull(request.keys?.toList()),
            epoch = Optional.presentIfNotNull(request.epoch),
            cursors = Optional.present(request.cursors.map { FormationCursor(it.key, it.seq) }),
        ))
    },
    { data ->
        val batch = data.formations
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
            StateEntry(entry.key, entry.seq, entry.value?.let { formation ->
                FormationState(
                    formation.id, formation.carCount,
                    formation.controlCar?.let { car ->
                        ControlCarState(PosDouble(car.pos.x, car.pos.y, car.pos.z), car.name, car.driver, car.doorOpen)
                    },
                    formation.driver, formation.speed.toFloat(),
                )
            })
        })
    },
)

internal val railGroupStatesSource = ApolloStateSource(
    { request ->
        WatchRailGroupStatesSubscription(RailGroupSubscription(
            keys = Optional.presentIfNotNull(request.keys?.map(Uuid::toString)),
            epoch = Optional.presentIfNotNull(request.epoch),
            cursors = Optional.present(request.cursors.map { RailGroupCursor(it.key.toString(), it.seq) }),
        ))
    },
    { data ->
        val batch = data.railGroups
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
            StateEntry(Uuid.parse(entry.key), entry.seq, entry.value?.let {
                RailGroupState(Uuid.parse(it.uuid), it.locked, it.reserved, it.trainOnRail, it.trainName)
            })
        })
    },
)

internal fun positionSelectionSource(target: String, tool: PositionTool) =
    ApolloStateSource(
        { WatchPositionSelectionSubscription(it.positionInput(), target, tool) },
        { data ->
            val batch = data.positions
            StateBatch(batch.epoch, batch.snapshot, batch.entries.map { StateEntry(it.key.blockPosition.toPos(), it.seq, it.value) })
        },
    )

internal suspend fun ApolloClient.beginPositionSelection(target: String, tool: PositionTool) {
    check(mutation(BeginPositionSelectionMutation(target, tool)).execute().dataOrThrow().startPositionSelection) {
        "Player is unavailable for position selection"
    }
}
