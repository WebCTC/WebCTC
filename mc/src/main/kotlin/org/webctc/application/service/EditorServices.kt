package org.webctc.application.service

import org.koin.core.annotation.Singleton
import org.webctc.application.port.DefinitionSaveRequests
import org.webctc.application.port.DefinitionSet
import org.webctc.application.port.EditorActor
import org.webctc.common.types.PosDouble
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.TeConOperateRequest
import org.webctc.common.types.waypoint.WayPoint
import kotlin.uuid.Uuid

internal class EditorDefinitions(
    val railGroups: RailGroupDefinitions,
    val waypoints: WayPointDefinitions,
    val teCons: TeConDefinitions,
)

// Legacy replies precede scheduling the save. GraphQL schedules it as part of the mutation.
internal class DefinitionChange<T>(val value: T, private val schedule: () -> Unit) {
    fun scheduleSave(): T {
        schedule()
        return value
    }
}

@Singleton
internal class RailGroupService(
    definitions: EditorDefinitions,
    private val runtime: RailGroupRuntimeService,
    private val saves: DefinitionSaveRequests,
) {
    private val definitions = definitions.railGroups

    fun groups() = definitions.groups()
    fun folders() = definitions.folders()
    fun find(id: Uuid) = definitions.group(id)
    fun folder(id: Uuid) = definitions.folder(id)
    fun watchState(id: Uuid) = runtime.watchState(id)

    fun create() = changed(definitions.add(RailGroup()))
    fun createFolder() = changed(definitions.add(RailGroupFolder()))
    fun save(id: Uuid, input: RailGroup) = definitions.update(id, input)?.let(::changed)
    fun saveFolder(id: Uuid, input: RailGroupFolder) = definitions.update(id, input)?.let(::changed)
    fun delete(id: Uuid) = definitions.removeGroup(id).takeIf { it }?.let(::changed)

    fun deleteFolder(id: Uuid): DefinitionChange<Boolean>? {
        val folder = definitions.folder(id) ?: return null
        return definitions.deleteFolderAndMoveContents(id, folder.parentUuid).takeIf { it }?.let(::changed)
    }

    private fun <T> changed(value: T) = DefinitionChange(value) { saves.requestSave(DefinitionSet.RAIL_GROUPS) }
}

@Singleton
internal class WayPointService(
    definitions: EditorDefinitions,
    private val saves: DefinitionSaveRequests,
) {
    private val definitions = definitions.waypoints

    fun waypoints() = definitions.all()
    fun idsStartingWith(prefix: String) = definitions.idsStartingWith(prefix)

    fun save(id: String, waypoint: WayPoint): WayPoint {
        definitions.put(id, waypoint)
        saves.requestSave(DefinitionSet.WAYPOINTS)
        return waypoint
    }

    fun createAt(id: String, displayName: String, position: PosDouble) = save(id, WayPoint(id, displayName, position))

    fun delete(id: String) {
        definitions.remove(id)
        saves.requestSave(DefinitionSet.WAYPOINTS)
    }

    fun deleteExisting(id: String): Boolean = definitions.remove(id).also { removed ->
        if (removed) saves.requestSave(DefinitionSet.WAYPOINTS)
    }
}

@Singleton
internal class TeConService(
    definitions: EditorDefinitions,
    private val control: TeConRuntimeService,
    private val saves: DefinitionSaveRequests,
) {
    private val definitions = definitions.teCons

    fun definitions() = definitions.definitions()
    fun find(id: Uuid) = definitions.find(id)
    fun create() = changed(definitions.add(TeCon()))
    fun save(id: Uuid, input: TeCon) = definitions.update(id, input).takeIf { it }?.let(::changed)
    fun delete(id: Uuid) = definitions.remove(id).takeIf { it }?.let(::changed)

    fun operate(id: Uuid, request: TeConOperateRequest, actor: EditorActor?) =
        definitions.find(id)?.let { control.operate(it, request, actor) }

    fun runtime(id: Uuid) = definitions.find(id)?.let(control::getRuntimeState)
    fun tick() = definitions.tick(control)

    // The original Nashorn getter exposes the definition itself, unlike query endpoints.
    fun legacyDefinition(id: Uuid): TeCon? = definitions.legacyDefinition(id)
    fun legacyRuntime(id: Uuid) = legacyDefinition(id)?.let(control::getRuntimeState)
    fun legacyOperate(id: Uuid, request: TeConOperateRequest) =
        legacyDefinition(id)?.let { control.operate(it, request, null) }

    private fun <T> changed(value: T) = DefinitionChange(value) { saves.requestSave(DefinitionSet.TE_CONS) }
}
