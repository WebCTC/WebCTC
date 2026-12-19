package org.webctc.application.port

import org.webctc.domain.PositionTool
import kotlin.uuid.Uuid

internal fun interface PositionToolPreparation {
    fun prepare(player: Uuid, tool: PositionTool, reuseExisting: Boolean): Boolean
}
