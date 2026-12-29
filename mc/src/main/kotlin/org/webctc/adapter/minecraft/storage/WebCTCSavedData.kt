package org.webctc.adapter.minecraft.storage

import net.minecraft.world.World
import org.webctc.railgroup.RailGroupData

internal data class WebCTCSavedData(
    val rails: RailCacheData,
    val signals: SignalCacheData,
    val waypoints: WayPointCacheData,
    val credentials: CredentialData,
    val railGroups: RailGroupData,
    val teCons: TeConData,
)

internal fun loadWebCTCSavedData(world: World): WebCTCSavedData {
    val rails = loadSavedData(world, "webctc_railcache_v2", ::RailCacheData)

    val signals = loadSavedData(world, "webctc_signalcache_v2", ::SignalCacheData)

    val waypoints = loadSavedData(world, "webctc_waypointcache", ::WayPointCacheData)
    val credentials = loadSavedData(world, "webctc_webauthn_credential", ::CredentialData)

    val railGroups = loadSavedData(world, "webctcex_railgroup", ::RailGroupData)

    val teCons = loadSavedData(world, "webctc_tecon", ::TeConData)
    return WebCTCSavedData(rails, signals, waypoints, credentials, railGroups, teCons)
}
