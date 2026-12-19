package org.webctc.graphql.resolver

import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.execution.annotation.GraphQLMutation
import org.webctc.graphql.scalar.GraphId
import org.webctc.stream.PositionTool
import org.webctc.stream.positionSelections
import kotlin.uuid.Uuid

@GraphQLMutation
internal class Mutation(private val prepareTool: (Uuid, PositionTool) -> Boolean) {
    fun startPositionSelection(target: GraphId, tool: PositionTool, context: ExecutionContext): Boolean {
        val player = context.requirePlayer()
        return positionSelections.start(player, tool, Uuid.parse(target)) { prepareTool(player, tool) }
    }
}
