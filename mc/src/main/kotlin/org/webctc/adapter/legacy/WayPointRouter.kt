package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.webctc.application.service.WayPointService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.webctc.common.types.waypoint.WayPoint
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class WayPointRouter(private val service: WayPointService, private val dispatcher: CoroutineDispatcher) : AbstractRouter() {
    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List waypoints", response = WayPoint::class, responseList = true)
        get {
            try {
                call.respond(withContext(dispatcher) { service.waypoints() })
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        authenticate("auth-session") {
            route("{id}") {
                @OpenApiRoute(
                    docPath = "/{id}",
                    summary = "Update a waypoint",
                    request = WayPoint::class,
                    response = WayPoint::class,
                    authenticated = true
                )
                patch {
                    val id = call.parameters["id"] ?: return@patch

                    val wayPoint: WayPoint = call.receive()

                    withContext(dispatcher) { service.save(id, wayPoint) }

                    call.respond(wayPoint)
                }

                @OpenApiRoute(docPath = "/{id}/delete", summary = "Delete a waypoint", authenticated = true)
                delete("/delete") {
                    val id = call.parameters["id"] ?: return@delete

                    withContext(dispatcher) { service.delete(id) }

                    call.respond(HttpStatusCode.OK)
                }
            }
        }
    }
}
