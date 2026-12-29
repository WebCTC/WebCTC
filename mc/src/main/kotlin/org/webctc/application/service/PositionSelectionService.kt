package org.webctc.application.service

import org.koin.core.annotation.Singleton
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.webctc.application.port.PositionToolPreparation
import org.webctc.domain.PositionSelections
import org.webctc.domain.PositionTool
import org.webctc.domain.stateBatches
import org.webctc.common.types.PosInt
import org.webctc.common.types.PositionSelectionRequest
import kotlin.uuid.Uuid

@Singleton
internal class PositionSelectionService(
    private val selections: PositionSelections,
    private val tools: PositionToolPreparation,
) {
    fun start(player: Uuid, tool: PositionTool, target: Uuid) =
        selections.start(player, tool, target) { tools.prepare(player, tool, true) }

    fun prepareLegacy(player: Uuid, tool: PositionTool) = tools.prepare(player, tool, false)

    fun watch(player: Uuid, tool: PositionTool, request: PositionSelectionRequest) = flow {
        val selection = selections.open(player, tool, request) { false } ?: error("Start the position selection first")
        try {
            emitAll(stateBatches(selection.stream, request.state))
        } finally {
            selections.close(selection)
        }
    }
    fun expire() = selections.expire()
    fun publish(player: Uuid, tool: PositionTool, position: PosInt) = selections.publish(player, tool, position)
}
