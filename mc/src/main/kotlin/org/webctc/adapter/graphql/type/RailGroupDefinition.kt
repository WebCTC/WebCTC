package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.railgroup.*
import org.webctc.adapter.graphql.input.PositionInput
import org.webctc.adapter.graphql.input.toPos
import org.webctc.adapter.graphql.scalar.GraphId
import kotlin.uuid.Uuid

internal class RailGroupDefinition(private val group: RailGroup) {
    val uuid: GraphId get() = group.uuid.toString()
    val name get() = group.name
    val railPosList get() = group.railPosList.map { it.toGraphPosition() }
    val rsPosList get() = group.rsPosList.map { KeyedPosition(it.x, it.y, it.z, it.key) }
    val nextRailGroupList: List<GraphId> get() = group.nextRailGroupList.map(Uuid::toString)
    val displayPosList get() = group.displayPosList.map { it.toGraphPosition() }
    val switchSettings get() = group.switchSettings.map(::RailSwitchSetting)
    val signalLevel get() = group.signalLevel
    val folderUuid: GraphId? get() = group.folderUuid?.toString()
}

internal data class KeyedPosition(val x: Int, val y: Int, val z: Int, val key: String)

internal class RailSwitchSetting(private val setting: SwitchSetting) {
    val name get() = setting.name
    val switchRsPos get() = setting.switchRsPos.map { it.toGraphPosition() }
    val settingMap get() = setting.settingMap.map { RailSettingEntry(it.key, it.value) }
}

internal data class RailSettingEntry(val key: String, val value: Boolean)

internal class RailGroupFolderDefinition(private val folder: RailGroupFolder) {
    val uuid: GraphId get() = folder.uuid.toString()
    val name get() = folder.name
    val parentUuid: GraphId? get() = folder.parentUuid?.toString()
}

data class RailGroupInput(
    val name: String,
    val railPosList: List<PositionInput>,
    val rsPosList: List<KeyedPositionInput>,
    val nextRailGroupList: List<GraphId>,
    val displayPosList: List<PositionInput>,
    val switchSettings: List<RailSwitchSettingInput>,
    val folderUuid: Optional<GraphId?>,
)

data class KeyedPositionInput(val x: Int, val y: Int, val z: Int, val key: String)

data class RailSwitchSettingInput(
    val name: String,
    val switchRsPos: List<PositionInput>,
    val settingMap: List<RailSettingEntryInput>,
)

data class RailSettingEntryInput(val key: String, val value: Boolean)

data class RailGroupFolderInput(val name: String, val parentUuid: Optional<GraphId?>)

internal fun RailGroupInput.toDomain(id: Uuid, previousFolder: () -> Uuid?) = RailGroup(
    uuid = id,
    name = name,
    railPosList = railPosList.map { it.toPos() }.toSet(),
    rsPosList = rsPosList.map { PosIntWithKey(it.x, it.y, it.z, it.key) }.toSet(),
    nextRailGroupList = nextRailGroupList.map(Uuid::parse).toSet(),
    displayPosList = displayPosList.map { it.toPos() }.toSet(),
    switchSettings = switchSettings.map { setting ->
        SwitchSetting(
            setting.name,
            setting.switchRsPos.map { it.toPos() }.toSet(),
            setting.settingMap.map { SettingEntry(it.key, it.value) }.toSet(),
        )
    }.toSet(),
    folderUuid = folderUuid.resolveId(previousFolder),
)

internal fun RailGroupFolderInput.toDomain(id: Uuid, previousParent: () -> Uuid?) =
    RailGroupFolder(id, name, parentUuid.resolveId(previousParent))

private fun Optional<GraphId?>.resolveId(previous: () -> Uuid?) = when (this) {
    Optional.Absent -> previous()
    is Optional.Present -> value?.let(Uuid::parse)
}
