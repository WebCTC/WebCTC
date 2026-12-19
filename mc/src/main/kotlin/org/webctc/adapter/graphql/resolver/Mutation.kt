package org.webctc.adapter.graphql.resolver

import org.koin.core.annotation.Singleton
import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.execution.annotation.GraphQLMutation
import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.type.*
import org.webctc.application.port.EditorActor
import org.webctc.application.service.RailGroupService
import org.webctc.application.service.TeConService
import org.webctc.application.service.WayPointService
import org.webctc.domain.PositionTool
import org.webctc.application.service.PositionSelectionService
import kotlin.uuid.Uuid

@GraphQLMutation
@Singleton
internal class Mutation(
    private val positions: PositionSelectionService,
    private val railGroups: RailGroupService,
    private val wayPoints: WayPointService,
    private val teCons: TeConService,
) {
    fun startPositionSelection(target: GraphId, tool: PositionTool, context: ExecutionContext): Boolean =
        positions.start(context.requirePlayer(), tool, Uuid.parse(target))

    fun createRailGroup(context: ExecutionContext): RailGroupDefinition {
        context.requireEditorSession()
        return RailGroupDefinition(railGroups.create().scheduleSave())
    }

    fun saveRailGroup(id: GraphId, input: RailGroupInput, context: ExecutionContext): RailGroupDefinition {
        context.requireEditorSession()
        val uuid = Uuid.parse(id)
        val change = railGroups.save(uuid, input.toDomain(uuid) { railGroups.find(uuid)?.folderUuid }) ?: error("Rail group not found")
        return RailGroupDefinition(change.scheduleSave())
    }

    fun deleteRailGroup(id: GraphId, context: ExecutionContext): Boolean {
        context.requireEditorSession()
        return railGroups.delete(Uuid.parse(id))?.scheduleSave() ?: error("Rail group not found")
    }

    fun createFolder(context: ExecutionContext): RailGroupFolderDefinition {
        context.requireEditorSession()
        return RailGroupFolderDefinition(railGroups.createFolder().scheduleSave())
    }

    fun saveFolder(id: GraphId, input: RailGroupFolderInput, context: ExecutionContext): RailGroupFolderDefinition {
        context.requireEditorSession()
        val uuid = Uuid.parse(id)
        val change = railGroups.saveFolder(uuid, input.toDomain(uuid) { railGroups.folder(uuid)?.parentUuid }) ?: error("Folder not found")
        return RailGroupFolderDefinition(change.scheduleSave())
    }

    fun deleteFolder(id: GraphId, context: ExecutionContext): Boolean {
        context.requireEditorSession()
        return railGroups.deleteFolder(Uuid.parse(id))?.scheduleSave() ?: error("Folder not found")
    }

    fun saveWaypoint(id: GraphId, input: WaypointInput, context: ExecutionContext): Waypoint {
        context.requireEditorSession()
        return Waypoint(wayPoints.save(id, input.toDomain()))
    }

    fun deleteWaypoint(id: GraphId, context: ExecutionContext): Boolean {
        context.requireEditorSession()
        wayPoints.delete(id)
        return true
    }

    fun createTeCon(context: ExecutionContext): TeConDefinition {
        context.requireEditorSession()
        return TeConDefinition(teCons.create().scheduleSave())
    }

    fun saveTeCon(id: GraphId, input: TeConInput, context: ExecutionContext): Boolean {
        context.requireEditorSession()
        val uuid = Uuid.parse(id)
        return teCons.save(uuid, input.toDomain(uuid))?.scheduleSave() ?: error("TeCon not found")
    }

    fun deleteTeCon(id: GraphId, context: ExecutionContext): Boolean {
        context.requireEditorSession()
        return teCons.delete(Uuid.parse(id))?.scheduleSave() ?: error("TeCon not found")
    }

    fun operateTeCon(id: GraphId, request: TeConOperateInput, context: ExecutionContext): TeConOperateResult {
        val session = context.requireEditorSession()
        val result = teCons.operate(Uuid.parse(id), request.toDomain(), EditorActor(session.id, session.uuid))
            ?: error("TeCon not found")
        return TeConOperateResult(result)
    }
}
