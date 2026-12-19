package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import org.webctc.common.types.PosInt
import org.webctc.common.types.signal.SignalData
import org.webctc.application.port.WorldRepository
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class SignalRouter(private val repository: WorldRepository, private val updates: LegacyWorldUpdates) : AbstractRouter() {
    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List cached signals", response = SignalData::class, responseList = true)
        get {
            this.call.respond(repository.cachedSignals())
        }
        @OpenApiRoute(summary = "Get a signal by block position", response = SignalData::class, query = "x,y,z")
        get("/signal") {
            val x = this.call.request.queryParameters["x"]?.toIntOrNull()
                ?: return@get this.call.respond(HttpStatusCode.BadRequest)
            val y = this.call.request.queryParameters["y"]?.toIntOrNull()
                ?: return@get this.call.respond(HttpStatusCode.BadRequest)
            val z = this.call.request.queryParameters["z"]?.toIntOrNull()
                ?: return@get this.call.respond(HttpStatusCode.BadRequest)


            val signal: SignalData? = getSignal(x, y, z)

            if (signal == null) {
                this.call.respond(HttpStatusCode.NotFound)
            } else {
                this.call.respond(signal)
            }
        }

        route("/{SignalPos}") {
            @OpenApiRoute(
                docPath = "/{SignalPos}",
                summary = "Get a signal by serialized position",
                response = SignalData::class
            )
            get {
                val signalPos = this.call.parameters["SignalPos"]?.toLongOrNull()
                    ?: return@get this.call.respond(HttpStatusCode.BadRequest)
                val signal: SignalData? = getSignal(signalPos)

                if (signal == null) {
                    this.call.respond(HttpStatusCode.NotFound)
                } else {
                    this.call.respond(signal)
                }
            }
        }

        route("/state") {
            @OpenApiRoute(docPath = "/state/ws", summary = "Subscribe to signal state")
            webSocket("/ws") {
                val uuids = receiveDeserialized<Set<PosInt>>()
                val connections = uuids.filter { getSignal(it) != null }.map { SignalStateWS(it, this) }
                updates.signalConnections.addAll(connections)
                try {
                    for (frame in incoming) {
                    }
                } finally {
                    updates.signalConnections.removeAll(connections.toSet())
                }
            }
        }
    }

    private fun getSignal(pos: PosInt): SignalData? {
        return repository.signal(pos)
    }

    private fun getSignal(serialized: Long): SignalData? {
        val pos = PosInt(serialized)
        return getSignal(pos)
    }

    private fun getSignal(x: Int, y: Int, z: Int): SignalData? {
        return getSignal(PosInt(x, y, z))
    }
}
