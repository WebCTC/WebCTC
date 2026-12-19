package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import com.apollographql.execution.annotation.GraphQLDefault
import org.webctc.common.types.StateCursor
import org.webctc.common.types.StateSubscription
import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.scalar.GraphLong
import kotlin.uuid.Uuid

internal data class RailGroupState(val uuid: GraphId, val locked: Boolean, val reserved: Boolean, val trainOnRail: Boolean, val trainName: String?)

internal data class RailGroupStateEntry(val key: GraphId, val seq: GraphLong, val value: RailGroupState?)

internal data class RailGroupStateBatch(val epoch: String, val snapshot: Boolean, val entries: List<RailGroupStateEntry>)

data class RailGroupSubscription(
    val keys: Optional<List<GraphId>?>,
    val epoch: Optional<String?>,
    @GraphQLDefault("[]") val cursors: List<RailGroupCursor>,
)

data class RailGroupCursor(val key: GraphId, val seq: GraphLong)

internal fun RailGroupSubscription.toRequest() = StateSubscription(
    keys.getOrNull()?.map(Uuid::parse)?.toSet(),
    epoch.getOrNull(),
    cursors.map { StateCursor(Uuid.parse(it.key), it.seq) },
)
