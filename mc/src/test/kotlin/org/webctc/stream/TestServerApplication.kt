package org.webctc.stream

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.bind
import org.koin.dsl.module
import org.webctc.application.service.WorldStateStreams
import org.webctc.adapter.minecraft.storage.*
import org.webctc.application.port.PositionToolPreparation
import org.webctc.domain.PositionTool
import org.webctc.railgroup.RailGroupData
import org.webctc.application.port.StateFeed
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.bootstrap.serverApplication

internal fun testServerApplication(
    streams: WorldStateStreams = WorldStateStreams(),
    railGroups: RailGroupData = RailGroupData("test-rail-groups"),
    teCons: TeConData = TeConData("test-tecons"),
    waypoints: WayPointCacheData = WayPointCacheData("test-waypoints"),
    signals: SignalCacheData = SignalCacheData("test-signals"),
    rails: RailCacheData = RailCacheData("test-rails"),
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    prepareTool: (kotlin.uuid.Uuid, PositionTool, Boolean) -> Boolean = { _, _, _ -> false },
) = serverApplication(
    WebCTCSavedData(
        rails = rails,
        signals = signals,
        waypoints = waypoints,
        credentials = CredentialData("test-credentials"),
        railGroups = railGroups,
        teCons = teCons,
    ),
    PlayerLoginKeys(),
).apply {
    modules(module {
        single { dispatcher }
        single { PositionToolPreparation(prepareTool) }
        single { streams } bind StateFeed::class
    })
}
