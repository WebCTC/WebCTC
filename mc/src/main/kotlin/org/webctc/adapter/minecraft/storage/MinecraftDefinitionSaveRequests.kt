package org.webctc.adapter.minecraft.storage

import org.webctc.application.port.DefinitionSaveRequests
import org.webctc.application.port.DefinitionSet
import org.koin.core.annotation.Singleton

@Singleton(binds = [DefinitionSaveRequests::class])
internal class MinecraftDefinitionSaveRequests(private val savedData: WebCTCSavedData) : DefinitionSaveRequests {
    override fun requestSave(definitions: DefinitionSet) {
        when (definitions) {
            DefinitionSet.RAIL_GROUPS -> savedData.railGroups.markDirty()
            DefinitionSet.WAYPOINTS -> savedData.waypoints.markDirty()
            DefinitionSet.TE_CONS -> savedData.teCons.markDirty()
        }
    }
}
