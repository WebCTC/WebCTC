package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.PosDouble
import org.webctc.common.types.waypoint.WayPoint
import org.webctc.common.types.waypoint.range.CircleRange
import org.webctc.common.types.waypoint.range.RectangleRange
import org.webctc.adapter.graphql.scalar.GraphId

internal class Waypoint(private val waypoint: WayPoint) {
    val identifyName: GraphId get() = waypoint.identifyName
    val displayName get() = waypoint.displayName
    val pos get() = waypoint.pos.toGraphPoint()
    val range get() = when (val range = waypoint.range) {
        is CircleRange -> WaypointRange(WaypointRangeKind.CIRCLE, center = range.center.toGraphPoint(), radius = range.radius)
        is RectangleRange -> WaypointRange(WaypointRangeKind.RECTANGLE, start = range.start.toGraphPoint(), end = range.end.toGraphPoint())
        else -> error("Unsupported waypoint range")
    }
}

internal data class WaypointPoint(val x: Double, val y: Double, val z: Double)
data class WaypointPointInput(val x: Double, val y: Double, val z: Double)

enum class WaypointRangeKind { CIRCLE, RECTANGLE }

internal data class WaypointRange(
    val kind: WaypointRangeKind,
    val center: WaypointPoint? = null,
    val radius: Double? = null,
    val start: WaypointPoint? = null,
    val end: WaypointPoint? = null,
)

data class WaypointRangeInput(
    val kind: WaypointRangeKind,
    val center: Optional<WaypointPointInput?>,
    val radius: Optional<Double?>,
    val start: Optional<WaypointPointInput?>,
    val end: Optional<WaypointPointInput?>,
)

data class WaypointInput(val identifyName: GraphId, val displayName: String, val pos: WaypointPointInput, val range: WaypointRangeInput)

internal fun WaypointInput.toDomain() = WayPoint(
    identifyName, displayName, pos.toPoint(),
    when (range.kind) {
        WaypointRangeKind.CIRCLE -> CircleRange(requireNotNull(range.center.getOrNull()).toPoint(), requireNotNull(range.radius.getOrNull()))
        WaypointRangeKind.RECTANGLE -> RectangleRange(
            requireNotNull(range.start.getOrNull()).toPoint(), requireNotNull(range.end.getOrNull()).toPoint(),
        )
    },
)

private fun PosDouble.toGraphPoint() = WaypointPoint(x, y, z)
private fun WaypointPointInput.toPoint() = PosDouble(x, y, z)
