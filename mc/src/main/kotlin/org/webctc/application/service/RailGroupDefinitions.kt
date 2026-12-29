package org.webctc.application.service

import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

internal class RailGroupDefinitions(
    groups: List<RailGroup> = emptyList(),
    folders: List<RailGroupFolder> = emptyList(),
) {
    private val groups = CopyOnWriteArrayList(groups)
    private val folders = CopyOnWriteArrayList(folders)

    fun groups(): List<RailGroup> = groups.map { it.snapshot() }
    fun folders(): List<RailGroupFolder> = folders.map { it.copy() }
    fun group(id: Uuid): RailGroup? = groupForRuntime(id)?.snapshot()
    fun folder(id: Uuid): RailGroupFolder? = folders.find { it.uuid == id }?.copy()

    fun add(group: RailGroup): RailGroup = group.also { groups.add(it.snapshot()) }
    fun add(folder: RailGroupFolder): RailGroupFolder = folder.also { folders.add(it.copy()) }

    fun update(id: Uuid, input: RailGroup): RailGroup? = groupForRuntime(id)?.let { stored ->
        stored.updateBy(input.snapshot())
        stored.snapshot()
    }

    fun update(id: Uuid, input: RailGroupFolder): RailGroupFolder? = folders.find { it.uuid == id }?.let { stored ->
        stored.updateBy(input)
        stored.copy()
    }

    fun removeGroup(id: Uuid): Boolean = groupForRuntime(id)?.let(groups::remove) ?: false

    fun deleteFolderAndMoveContents(id: Uuid, destination: Uuid?): Boolean {
        val folder = folders.find { it.uuid == id } ?: return false
        folders.forEach { if (it.parentUuid == id) it.parentUuid = destination }
        groups.forEach { if (it.folderUuid == id) it.folderUuid = destination }
        return folders.remove(folder)
    }

    fun restore(groups: List<RailGroup>, folders: List<RailGroupFolder>) {
        this.groups.clear()
        this.groups.addAll(groups)
        this.folders.clear()
        this.folders.addAll(folders)
    }

    // Runtime updates signal levels in stored order and retains the selected group for legacy v1.
    internal fun groupForRuntime(id: Uuid): RailGroup? = groups.find { it.uuid == id }
    internal fun forEachGroup(action: (RailGroup) -> Unit) = groups.forEach(action)

    private fun RailGroup.snapshot() = copy(
        railPosList = railPosList.toSet(),
        rsPosList = rsPosList.toSet(),
        nextRailGroupList = nextRailGroupList.toSet(),
        displayPosList = displayPosList.toSet(),
        switchSettings = switchSettings.map { setting ->
            setting.copy(switchRsPos = setting.switchRsPos.toSet(), settingMap = setting.settingMap.map { it.copy() }.toSet())
        }.toSet(),
    )
}
