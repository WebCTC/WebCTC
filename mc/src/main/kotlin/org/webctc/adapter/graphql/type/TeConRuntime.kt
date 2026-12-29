package org.webctc.adapter.graphql.type

import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.scalar.GraphLong

internal data class TeConRuntimeBatch(
    val target: GraphId,
    val epoch: String,
    val snapshot: Boolean,
    val entries: List<TeConRuntimeEntry>,
)

internal data class TeConRuntimeEntry(val seq: GraphLong, val leverStates: List<TeConRuntimeLever>?)

internal data class TeConRuntimeLever(
    val leverId: String,
    val activeSide: TeConRuntimeSide?,
    val routeId: String?,
    val actionName: String,
    val cancelable: Boolean,
)

enum class TeConRuntimeSide { L, R }

internal fun org.webctc.common.types.tecon.TeConLeverRuntimeState.toGraphLever() = TeConRuntimeLever(
    leverId,
    when (activeSide) {
        org.webctc.common.types.tecon.TeConLeverSide.L -> TeConRuntimeSide.L
        org.webctc.common.types.tecon.TeConLeverSide.R -> TeConRuntimeSide.R
        null -> null
    },
    routeId, actionName, cancelable,
)
