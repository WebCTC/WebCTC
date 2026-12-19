package utils

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.StateBatch
import org.webctc.common.types.StateEntry
import org.webctc.common.types.tecon.TeConLeverRuntimeState
import org.webctc.common.types.tecon.TeConLeverSide
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.front.graphql.WatchTeConRuntimeSubscription
import org.webctc.front.graphql.type.TeConRuntimeSide as GraphSide

internal fun useTeConRuntime(target: String): TeConRuntimeState? =
    useKeyedStateSubscription(teConRuntimeSource, setOf(target))[target]

private val teConRuntimeSource = ApolloStateSource(
    { request ->
        WatchTeConRuntimeSubscription(
            target = requireNotNull(request.keys).single(),
            epoch = Optional.presentIfNotNull(request.epoch),
            seq = Optional.presentIfNotNull(request.cursors.singleOrNull()?.seq),
        )
    },
    { data ->
        val batch = data.teConRuntime
        StateBatch(batch.epoch, batch.snapshot, batch.entries.map { entry ->
            StateEntry(batch.target, entry.seq, entry.leverStates?.let { levers ->
                TeConRuntimeState(levers.map { lever ->
                    val side = when (lever.activeSide) {
                        GraphSide.L -> TeConLeverSide.L
                        GraphSide.R -> TeConLeverSide.R
                        else -> null
                    }
                    TeConLeverRuntimeState(lever.leverId, side, lever.routeId, lever.actionName, lever.cancelable)
                })
            })
        })
    },
)
