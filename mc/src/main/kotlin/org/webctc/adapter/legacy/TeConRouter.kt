package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.webctc.adapter.http.auth.UserSession
import org.webctc.application.port.EditorActor
import org.webctc.application.service.TeConService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.TeConOperateRequest
import org.webctc.common.types.tecon.TeConOperateResponse
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter
import kotlin.uuid.Uuid

@Singleton
internal class TeConRouter(private val service: TeConService, private val dispatcher: CoroutineDispatcher) : AbstractRouter() {
    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List TeCon entries", response = TeCon::class, responseList = true)
        get {
            call.respond(service.definitions())
        }

        @OpenApiRoute(summary = "Get a TeCon entry", response = TeCon::class)
        get("/{TeCon}") {
            val teCon = service.getTeCon(call) ?: return@get
            call.respond(teCon)
        }

        @OpenApiRoute(summary = "Get TeCon runtime state", response = TeConRuntimeState::class)
        get("/{TeCon}/runtime") {
            val teCon = service.getTeCon(call) ?: return@get
            val runtime = withContext(dispatcher) { service.runtime(teCon.uuid) } ?: return@get
            call.respond(runtime)
        }

        authenticate("auth-session") {
            @OpenApiRoute(summary = "Create a TeCon entry", response = TeCon::class, authenticated = true)
            post {
                val change = withContext(dispatcher) { service.create() }
                change.respondAndScheduleSave(dispatcher) { call.respond(change.value) }
            }

            route("/{TeCon}") {
                @OpenApiRoute(
                    docPath = "/{TeCon}/operate",
                    summary = "Operate a TeCon entry",
                    request = TeConOperateRequest::class,
                    response = TeConOperateResponse::class,
                    authenticated = true
                )
                post("/operate") {
                    val teCon = service.getTeCon(call) ?: return@post
                    val request = call.receive<TeConOperateRequest>()
                    val session = call.principal<UserSession>()
                    val actor = session?.let { EditorActor(it.id, it.uuid) }
                    val response = withContext(dispatcher) { service.operate(teCon.uuid, request, actor) } ?: return@post
                    call.respond(if (response.ok) HttpStatusCode.OK else HttpStatusCode.Conflict, response)
                }

                @OpenApiRoute(
                    docPath = "/{TeCon}",
                    summary = "Update a TeCon entry",
                    request = TeCon::class,
                    authenticated = true
                )
                put {
                    val tecon = service.getTeCon(call) ?: return@put
                    val newTeCon = call.receive<TeCon>()
                    val change = withContext(dispatcher) { service.save(tecon.uuid, newTeCon) } ?: return@put
                    change.respondAndScheduleSave(dispatcher) { call.respond(HttpStatusCode.OK) }
                }

                @OpenApiRoute(docPath = "/{TeCon}", summary = "Delete a TeCon entry", authenticated = true)
                delete {
                    val teCon = service.getTeCon(call) ?: return@delete
                    val change = withContext(dispatcher) { service.delete(teCon.uuid) } ?: return@delete
                    change.respondAndScheduleSave(dispatcher) { call.respond(HttpStatusCode.OK) }
                }
            }
        }
    }
}

private fun TeConService.getTeCon(call: ApplicationCall) = call.parameters["TeCon"]?.let { Uuid.parse(it) }?.let(::find)
