package org.webctc.stream

import org.webctc.common.types.PosInt
import org.webctc.common.types.PositionSelectionRequest
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

internal enum class PositionTool(val itemName: String) {
    BLOCK("BlockPosSetter"),
    SIGNAL("SignalPosSetter"),
}

internal class PositionSelections(private val now: () -> Long = System::nanoTime) {
    class Selection {
        val stream = StateStream<PosInt, Long>()
        val clicks = mutableMapOf<PosInt, Long>()
        var connections = 0
        var disconnectedAt = 0L
    }

    private data class PlayerTool(val player: Uuid, val tool: PositionTool)
    private data class SelectionKey(val playerTool: PlayerTool, val selectionId: Uuid)

    private val selections = mutableMapOf<SelectionKey, Selection>()
    private val clickTargetByPlayerTool = mutableMapOf<PlayerTool, Uuid>()
    private val reconnectWindow = 5.minutes.inWholeNanoseconds

    @Synchronized
    fun start(player: Uuid, tool: PositionTool, id: Uuid, prepare: () -> Boolean): Boolean =
        startSelection(SelectionKey(PlayerTool(player, tool), id), prepare) != null

    @Synchronized
    fun open(
        player: Uuid,
        tool: PositionTool,
        request: PositionSelectionRequest,
        prepare: () -> Boolean,
    ): Selection? {
        expire()
        val playerTool = PlayerTool(player, tool)
        val key = SelectionKey(playerTool, request.selectionId)
        val existing = selections[key]
        val selection = when {
            existing != null -> existing
            // A reconnect to an expired selection gets a fresh stream without preparing the tool.
            request.state.epoch != null -> Selection().also { selections[key] = it }
            else -> startSelection(key, prepare) ?: return null
        }
        clickTargetByPlayerTool.putIfAbsent(playerTool, key.selectionId)
        selection.connections++
        return selection
    }

    private fun startSelection(key: SelectionKey, prepare: () -> Boolean): Selection? {
        expire()
        selections[key]?.let { return it }
        if (!prepare()) return null

        val selection = Selection().also { it.disconnectedAt = now() }
        selections[key] = selection
        clickTargetByPlayerTool[key.playerTool] = key.selectionId
        return selection
    }

    @Synchronized
    fun close(selection: Selection) {
        if (--selection.connections == 0) selection.disconnectedAt = now()
    }

    @Synchronized
    fun publish(player: Uuid, tool: PositionTool, position: PosInt): Boolean {
        expire()
        val playerTool = PlayerTool(player, tool)
        val selectionId = clickTargetByPlayerTool[playerTool] ?: return false
        val selection = selections.getValue(SelectionKey(playerTool, selectionId))
        selection.clicks[position] = (selection.clicks[position] ?: 0) + 1
        selection.stream.publish(selection.clicks)
        return selection.connections > 0
    }

    @Synchronized
    fun expire() {
        val time = now()
        selections.entries.removeAll { (key, selection) ->
            val expired = selection.connections == 0 && time - selection.disconnectedAt >= reconnectWindow
            if (expired) clickTargetByPlayerTool.remove(key.playerTool, key.selectionId)
            expired
        }
    }

    @Synchronized
    fun reset() {
        selections.values.forEach { it.stream.reset(emptyMap()) }
        selections.clear()
        clickTargetByPlayerTool.clear()
    }
}

internal val positionSelections = PositionSelections()
