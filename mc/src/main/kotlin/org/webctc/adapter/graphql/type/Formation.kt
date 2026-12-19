package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import com.apollographql.execution.annotation.GraphQLDefault
import org.webctc.common.types.StateCursor
import org.webctc.common.types.StateSubscription
import org.webctc.adapter.graphql.scalar.GraphLong

internal data class FormationState(
    val id: GraphLong,
    val carCount: Int,
    val driver: String,
    val speed: Double,
    val controlCar: ControlCarState?
)

internal data class FormationStateEntry(val key: GraphLong, val seq: GraphLong, val value: FormationState?)

internal data class FormationStateBatch(
    val epoch: String,
    val snapshot: Boolean,
    val entries: List<FormationStateEntry>
)

data class FormationSubscription(
    val keys: Optional<List<GraphLong>?>,
    val epoch: Optional<String?>,
    @GraphQLDefault("[]") val cursors: List<FormationCursor>,
)

data class FormationCursor(val key: GraphLong, val seq: GraphLong)

internal fun FormationSubscription.toRequest() = StateSubscription(
    keys.getOrNull()?.toSet(), epoch.getOrNull(), cursors.map { StateCursor(it.key, it.seq) },
)
