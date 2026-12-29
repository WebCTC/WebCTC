package org.webctc.adapter.legacy

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.webctc.common.types.trains.FormationData
import org.webctc.common.types.trains.FormationEntityData
import org.webctc.common.types.trains.TrainData
import org.webctc.application.port.WorldRepository
import org.webctc.openapi.OpenApiRoute
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class FormationsRouter(private val repository: WorldRepository) : AbstractRouter() {

    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List formations", response = FormationData::class, responseList = true)
        get {
            call.respond(repository.formations())
        }
        @OpenApiRoute(summary = "Get a formation", response = FormationData::class)
        get("/{FormationID}") {
            val formationId = call.parameters["FormationID"]!!.toLong()
            val formation = repository.formation(formationId)

            if (formation == null) {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respond(formation)
            }
        }
        @OpenApiRoute(summary = "List trains in a formation", response = TrainData::class, responseList = true)
        get("/{FormationID}/trains") {
            val formationId = call.parameters["FormationID"]!!.toLong()
            val trains = repository.formationTrains(formationId)

            if (trains == null) {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respond(trains)
            }
        }
    }
}
