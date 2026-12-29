package org.webctc.bootstrap

import kotlinx.coroutines.CoroutineDispatcher
import org.koin.core.KoinApplication
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module
import org.koin.core.annotation.Singleton
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.plugin.module.dsl.module
import org.webctc.adapter.graphql.GraphQLRouter
import org.webctc.adapter.http.SpaRouter
import org.webctc.adapter.http.auth.AuthRouter
import org.webctc.adapter.http.auth.CredentialStore
import org.webctc.adapter.legacy.*
import org.webctc.adapter.minecraft.storage.RtmCaches
import org.webctc.adapter.minecraft.storage.WebCTCSavedData
import org.webctc.application.port.WorldSnapshotCache
import org.webctc.application.service.EditorDefinitions
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.domain.PositionSelections

@Module
@ComponentScan(
    "org.webctc.application.service",
    "org.webctc.adapter.minecraft",
    "org.webctc.adapter.rtm",
    "org.webctc.adapter.graphql",
    "org.webctc.adapter.legacy",
    "org.webctc.adapter.http",
)
private class ServerComponents {
    @Singleton
    fun editorDefinitions(savedData: WebCTCSavedData) = EditorDefinitions(
        savedData.railGroups.definitions,
        savedData.waypoints.definitions,
        savedData.teCons.definitions,
    )

    @Singleton
    fun credentials(savedData: WebCTCSavedData, dispatcher: CoroutineDispatcher): CredentialStore =
        savedData.credentials.store(dispatcher)

    @Singleton(binds = [WorldSnapshotCache::class])
    fun worldCaches(savedData: WebCTCSavedData) = RtmCaches(savedData.rails, savedData.signals)

    @Singleton
    fun positionSelections() = PositionSelections()
}

internal fun serverApplication(
    savedData: WebCTCSavedData,
    loginKeys: PlayerLoginKeys,
): KoinApplication = koinApplication {
    module<ServerComponents>()
    modules(module {
        single { savedData }
        single { loginKeys }
    })
}

internal fun serverRoutes(application: KoinApplication): Map<String, org.webctc.adapter.http.AbstractRouter> {
    val koin = application.koin
    return linkedMapOf(
        "/" to koin.get<SpaRouter>(),
        "/api" to koin.get<ApiRouter>(),
        "/api/formations" to koin.get<FormationsRouter>(),
        "/api/trains" to koin.get<TrainsRouter>(),
        "/api/rails" to koin.get<RailRouter>(),
        "/api/signals" to koin.get<SignalRouter>(),
        "/api/waypoints" to koin.get<WayPointRouter>(),
        "/api/railgroups" to koin.get<RailGroupRouter>(),
        "/api/tecons" to koin.get<TeConRouter>(),
        "/auth" to koin.get<AuthRouter>(),
        "/graphql" to koin.get<GraphQLRouter>(),
    )
}
