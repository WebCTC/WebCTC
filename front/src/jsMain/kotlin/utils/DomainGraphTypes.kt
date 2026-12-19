package utils

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.PosDouble
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.*
import org.webctc.common.types.railgroup.*
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.waypoint.WayPoint
import org.webctc.common.types.waypoint.range.CircleRange
import org.webctc.common.types.waypoint.range.RectangleRange
import org.webctc.front.graphql.fragment.*
import org.webctc.front.graphql.type.*
import kotlin.uuid.Uuid

internal fun BlockPosition.toPos() = PosInt(x, y, z)
internal fun PosInt.toInput() = PositionInput(x, y, z)

internal fun RailFields.toDomain() = LargeRailData(pos.blockPosition.toPos(), isTrainOnRail, railMaps.map { map ->
    val start = map.startRP.railPositionFields.toDomain()
    val end = map.endRP.railPositionFields.toDomain()
    val neighbors = NeighborPos(map.neighborPos.startRP.blockPosition.toPos(), map.neighborPos.endRP.blockPosition.toPos())
    map.isNotActive?.let { RailMapSwitchData(start, end, map.length, neighbors, it) }
        ?: RailMapData(start, end, map.length, neighbors)
}, turning)

private fun RailPositionFields.toDomain() =
    WebCTCRailPosition(blockX, blockY, blockZ, switchType.toByte(), direction.toByte(), height.toByte(), posX, posY, posZ)

internal fun SignalFields.toDomain() = SignalData(pos.blockPosition.toPos(), rotation.toFloat(), signalLevel, blockDirection, modelName)

internal fun RailGroupFields.toDomain() = RailGroup(
    Uuid.parse(uuid), name, railPosList.map { it.blockPosition.toPos() }.toSet(),
    rsPosList.map { PosIntWithKey(it.x, it.y, it.z, it.key) }.toSet(),
    nextRailGroupList.map(Uuid::parse).toSet(), displayPosList.map { it.blockPosition.toPos() }.toSet(),
    switchSettings.map { setting ->
        SwitchSetting(setting.name, setting.switchRsPos.map { it.blockPosition.toPos() }.toSet(),
            setting.settingMap.map { SettingEntry(it.key, it.value) }.toSet())
    }.toSet(),
    signalLevel, folderUuid?.let(Uuid::parse),
)

internal fun RailGroup.toGraphInput() = RailGroupInput(
    name, railPosList.map(PosInt::toInput), rsPosList.map { KeyedPositionInput(it.x, it.y, it.z, it.key) },
    nextRailGroupList.map(Uuid::toString), displayPosList.map(PosInt::toInput),
    switchSettings.map { setting ->
        RailSwitchSettingInput(setting.name, setting.switchRsPos.map(PosInt::toInput),
            setting.settingMap.map { RailSettingEntryInput(it.key, it.value) })
    },
    Optional.Present(folderUuid?.toString()),
)

internal fun FolderFields.toDomain() = RailGroupFolder(Uuid.parse(uuid), name, parentUuid?.let(Uuid::parse))
internal fun RailGroupFolder.toGraphInput() = RailGroupFolderInput(name, Optional.Present(parentUuid?.toString()))

internal fun WaypointFields.toDomain() = WayPoint(
    identifyName, displayName, pos.waypointPointFields.toDomain(),
    when (range.kind) {
        WaypointRangeKind.CIRCLE -> CircleRange(requireNotNull(range.center).waypointPointFields.toDomain(), requireNotNull(range.radius))
        WaypointRangeKind.RECTANGLE -> RectangleRange(
            requireNotNull(range.start).waypointPointFields.toDomain(), requireNotNull(range.end).waypointPointFields.toDomain(),
        )
        WaypointRangeKind.UNKNOWN__ -> error("Unknown waypoint range")
    },
)

internal fun WayPoint.toGraphInput() = WaypointInput(identifyName, displayName, pos.toGraphPoint(), when (val range = range) {
    is CircleRange -> WaypointRangeInput(WaypointRangeKind.CIRCLE, center = Optional.Present(range.center.toGraphPoint()),
        radius = Optional.Present(range.radius))
    is RectangleRange -> WaypointRangeInput(WaypointRangeKind.RECTANGLE, start = Optional.Present(range.start.toGraphPoint()),
        end = Optional.Present(range.end.toGraphPoint()))
    else -> error("Unsupported waypoint range")
})

private fun WaypointPointFields.toDomain() = PosDouble(x, y, z)
private fun PosDouble.toGraphPoint() = WaypointPointInput(x, y, z)
