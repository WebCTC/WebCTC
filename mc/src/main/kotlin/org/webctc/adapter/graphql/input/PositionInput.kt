package org.webctc.adapter.graphql.input

import com.apollographql.apollo.api.Optional
import com.apollographql.execution.annotation.GraphQLDefault
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateCursor
import org.webctc.common.types.StateSubscription
import org.webctc.adapter.graphql.scalar.GraphLong

data class PositionInput(val x: Int, val y: Int, val z: Int)

data class PositionSubscription(
    val keys: Optional<List<PositionInput>?>,
    val epoch: Optional<String?>,
    @GraphQLDefault("[]") val cursors: List<PositionCursor>,
)

data class PositionCursor(val key: PositionInput, val seq: GraphLong)

internal fun PositionInput.toPos() = PosInt(x, y, z)

internal fun PositionSubscription.toRequest() = StateSubscription(
    keys.getOrNull()?.map(PositionInput::toPos)?.toSet(),
    epoch.getOrNull(),
    cursors.map { StateCursor(it.key.toPos(), it.seq) },
)
