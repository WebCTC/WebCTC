package org.webctc.adapter.graphql.resolver

import org.koin.core.annotation.Singleton
import com.apollographql.execution.annotation.GraphQLQuery
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.type.*
import org.webctc.application.service.RailGroupService
import org.webctc.application.service.TeConService
import org.webctc.application.service.WayPointService
import org.webctc.application.port.WorldRepository
import kotlin.uuid.Uuid

@GraphQLQuery
@Singleton
internal class Query(
    private val world: WorldRepository,
    private val railGroups: RailGroupService,
    private val teCons: TeConService,
    private val wayPoints: WayPointService,
    private val dispatcher: CoroutineDispatcher,
) {
    val subscriptionService: Boolean = true

    fun editRails(): List<RailState> = world.cachedRails().map(::RailState)
    fun editSignals(): List<SignalState> = world.cachedSignals().map(::SignalState)
    suspend fun railGroupDefinitions(): List<RailGroupDefinition> =
        withContext(dispatcher) { railGroups.groups() }.map(::RailGroupDefinition)
    suspend fun railGroupDefinition(id: GraphId): RailGroupDefinition? =
        withContext(dispatcher) { railGroups.find(Uuid.parse(id)) }?.let(::RailGroupDefinition)
    suspend fun railGroupFolders(): List<RailGroupFolderDefinition> =
        withContext(dispatcher) { railGroups.folders() }.map(::RailGroupFolderDefinition)
    suspend fun waypoints(): List<Waypoint> =
        withContext(dispatcher) { wayPoints.waypoints() }.map(::Waypoint)
    suspend fun teCons(): List<TeConDefinition> =
        withContext(dispatcher) { teCons.definitions() }.map(::TeConDefinition)
    suspend fun teCon(id: GraphId): TeConDefinition? =
        withContext(dispatcher) { teCons.find(Uuid.parse(id)) }?.let(::TeConDefinition)
}
