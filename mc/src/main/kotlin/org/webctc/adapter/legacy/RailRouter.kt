package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.toPosInt
import org.webctc.application.port.WorldRepository
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class RailRouter(private val repository: WorldRepository, private val updates: LegacyWorldUpdates) : AbstractRouter() {
    private val logger = org.slf4j.LoggerFactory.getLogger(RailRouter::class.java)

    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List cached rails", response = LargeRailData::class, responseList = true)
        get {
            call.respond(repository.cachedRails())
        }
        @OpenApiRoute(summary = "Get a rail by block position", response = LargeRailData::class, query = "x,y,z")
        get("/rail") {
            val x = call.request.queryParameters["x"]?.toIntOrNull()
            val y = call.request.queryParameters["y"]?.toIntOrNull()
            val z = call.request.queryParameters["z"]?.toIntOrNull()
            val rail = if (x != null && y != null && z != null) repository.rail(PosInt(x, y, z)) else null
            if (rail == null) {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respond(rail)
            }
        }
        @OpenApiRoute(summary = "Subscribe to rail updates")
        webSocket("/ws") {
            val thisConnection = Connection(this)
            try {
                updates.railConnections += thisConnection
                for (frame in incoming) {
                }
            } catch (e: Exception) {
                logger.warn("Legacy rail update failed", e)
            } finally {
                updates.railConnections -= thisConnection
            }
        }
    }
}
