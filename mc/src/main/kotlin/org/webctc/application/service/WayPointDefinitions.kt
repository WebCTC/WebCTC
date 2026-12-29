package org.webctc.application.service

import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.waypoint.WayPoint

internal class WayPointDefinitions {
    private val waypoints = linkedMapOf<String, WayPoint>()

    fun all(): List<WayPoint> = waypoints.values.map { it.snapshot() }
    fun idsStartingWith(prefix: String): List<String> = waypoints.keys.filter { it.startsWith(prefix) }
    fun forPersistence(): Map<String, WayPoint> = waypoints.mapValues { (_, waypoint) -> waypoint.snapshot() }

    fun put(id: String, waypoint: WayPoint) {
        waypoints[id] = waypoint.snapshot()
    }

    fun remove(id: String): Boolean = waypoints.remove(id) != null

    fun restore(values: Map<String, WayPoint>) {
        waypoints.clear()
        waypoints.putAll(values)
    }

    private fun WayPoint.snapshot() = kotlinxJson.decodeFromString<WayPoint>(kotlinxJson.encodeToString(this))
}
