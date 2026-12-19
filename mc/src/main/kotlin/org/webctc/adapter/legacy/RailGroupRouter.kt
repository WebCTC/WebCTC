package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import io.ktor.server.websocket.*
import org.webctc.adapter.http.auth.UserSession
import org.webctc.application.service.RailGroupService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter
import org.webctc.domain.PositionTool
import org.webctc.application.service.PositionSelectionService
import kotlin.uuid.Uuid

@Singleton
internal class RailGroupRouter(
    private val service: RailGroupService,
    private val dispatcher: CoroutineDispatcher,
    private val positions: PositionSelectionService,
    private val legacyPositions: LegacyPositionSockets,
    private val updates: LegacyWorldUpdates,
) : AbstractRouter() {

    private suspend fun preparePositionTool(player: Uuid, tool: PositionTool) =
        withContext(dispatcher) { positions.prepareLegacy(player, tool) }

    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List rail groups", response = RailGroup::class, responseList = true)
        get {
            call.respond(service.groups())
        }

        route("/folders") {
            @OpenApiRoute(
                docPath = "/folders",
                summary = "List rail group folders",
                response = RailGroupFolder::class,
                responseList = true
            )
            get {
                call.respond(service.folders())
            }
            authenticate("auth-session") {
                @OpenApiRoute(
                    docPath = "/folders",
                    summary = "Create a rail group folder",
                    response = RailGroupFolder::class,
                    authenticated = true
                )
                post {
                    val change = withContext(dispatcher) { service.createFolder() }
                    change.respondAndScheduleSave(dispatcher) { call.respond(change.value) }
                }
                route("/{Folder}") {
                    @OpenApiRoute(
                        docPath = "/folders/{Folder}",
                        summary = "Update a rail group folder",
                        request = RailGroupFolder::class,
                        response = RailGroupFolder::class,
                        authenticated = true
                    )
                    put {
                        val folder = service.getFolder(call) ?: return@put
                        val updated: RailGroupFolder = call.receive()
                        val change = withContext(dispatcher) { service.saveFolder(folder.uuid, updated) } ?: return@put
                        change.respondAndScheduleSave(dispatcher) { call.respond(change.value) }
                    }
                    @OpenApiRoute(
                        docPath = "/folders/{Folder}",
                        summary = "Delete a rail group folder",
                        authenticated = true
                    )
                    delete {
                        val folder = service.getFolder(call) ?: return@delete
                        val change = withContext(dispatcher) { service.deleteFolder(folder.uuid) } ?: return@delete
                        change.respondAndScheduleSave(dispatcher) { call.respond(HttpStatusCode.OK) }
                    }
                }
            }
        }

        route("/{RailGroup}") {
            @OpenApiRoute(docPath = "/{RailGroup}", summary = "Get a rail group", response = RailGroup::class)
            get {
                service.getRailGroup(call)?.let { call.respond(it) }
            }
        }

        route("/state") {
            @OpenApiRoute(docPath = "/state/ws", summary = "Subscribe to rail group state")
            webSocket("/ws") {
                val uuids = receiveDeserialized<Set<Uuid>>()
                val connections = uuids.mapNotNull { uuid ->
                    service.watchState(uuid)?.let { reader -> RailGroupStateWS(uuid, reader, this) }
                }
                updates.railGroupConnections.addAll(connections)
                try {
                    for (frame in incoming) {
                    }
                } finally {
                    updates.railGroupConnections.removeAll(connections.toSet())
                }
            }
        }

        authenticate("auth-session") {
            @OpenApiRoute(summary = "Create a rail group", response = RailGroup::class, authenticated = true)
            post {
                val change = withContext(dispatcher) { service.create() }
                change.respondAndScheduleSave(dispatcher) { call.respond(change.value) }
            }

            route("/{RailGroup}") {
                @OpenApiRoute(docPath = "/{RailGroup}", summary = "Delete a rail group", authenticated = true)
                delete {
                    val railGroup = service.getRailGroup(call) ?: return@delete

                    val change = withContext(dispatcher) { service.delete(railGroup.uuid) } ?: return@delete
                    change.respondAndScheduleSave(dispatcher) { call.respond(HttpStatusCode.OK) }
                }
                @OpenApiRoute(
                    docPath = "/{RailGroup}",
                    summary = "Update a rail group",
                    request = RailGroup::class,
                    response = RailGroup::class,
                    authenticated = true
                )
                put {
                    val oldRailGroup = service.getRailGroup(call) ?: return@put
                    val railGroup: RailGroup = call.receive()

                    val change = withContext(dispatcher) { service.save(oldRailGroup.uuid, railGroup) } ?: return@put
                    change.respondAndScheduleSave(dispatcher) { call.respond(railGroup) }
                }
            }
            route("ws") {
                @OpenApiRoute(docPath = "/ws/block", summary = "Start block position selection", authenticated = true)
                webSocket("/block") {
                    val uuid = call.sessions.get<UserSession>()?.uuid ?: return@webSocket
                    legacyPositions.run(this, ::preparePositionTool, uuid, PositionTool.BLOCK)
                }
                @OpenApiRoute(docPath = "/ws/signal", summary = "Start signal position selection", authenticated = true)
                webSocket("/signal") {
                    val uuid = call.sessions.get<UserSession>()?.uuid ?: return@webSocket
                    legacyPositions.run(this, ::preparePositionTool, uuid, PositionTool.SIGNAL)
                }

            }
        }
    }
}

private suspend fun RailGroupService.getFolder(call: ApplicationCall): RailGroupFolder? {
    val uuid = call.parameters["Folder"]?.let { Uuid.parse(it) }
    val folder = uuid?.let(::folder)
    if (folder == null) call.respond(HttpStatusCode.NotFound)
    return folder
}

private suspend fun RailGroupService.getRailGroup(call: ApplicationCall): RailGroup? {
    val uuid = call.parameters["RailGroup"]?.let { Uuid.parse(it) }
    val railGroup = uuid?.let(::find)
    if (railGroup == null) {
        call.respond(HttpStatusCode.NotFound)
    }
    return railGroup
}
