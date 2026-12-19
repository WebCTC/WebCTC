package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.webctc.common.types.PosDouble
import org.webctc.common.types.trains.CustomButtonData
import org.webctc.common.types.trains.TrainData
import org.webctc.application.port.WorldRepository
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class TrainsRouter(private val repository: WorldRepository) : AbstractRouter() {

    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List trains", response = TrainData::class, responseList = true)
        get {
            call.respond(
                repository.trains()
            )
        }
        @OpenApiRoute(summary = "Get a train", response = TrainData::class)
        get("/{EntityId}") {
            val eId = call.parameters["EntityId"]?.toInt()
            val entity = if (eId == null) null else repository.train(eId)

            if (entity == null) {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respond(entity)
            }
        }
    }
}
