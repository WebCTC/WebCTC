package org.webctc.application.port

internal enum class DefinitionSet { RAIL_GROUPS, WAYPOINTS, TE_CONS }

internal fun interface DefinitionSaveRequests {
    fun requestSave(definitions: DefinitionSet)
}
