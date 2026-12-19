package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagString
import org.webctc.application.service.RailGroupDefinitions
import org.webctc.common.types.PosInt
import org.webctc.common.types.railgroup.*
import kotlin.uuid.Uuid

internal fun readRailGroups(nbt: NBTTagCompound, definitions: RailGroupDefinitions) {
    definitions.restore(
        nbt.getTagList("RailGroupData", 10).toList().map(RailGroup::readFromNBT),
        nbt.getTagList("RailGroupFolderData", 10).toList().map(RailGroupFolder::readFromNBT),
    )
}

internal fun writeRailGroups(nbt: NBTTagCompound, groups: List<RailGroup>, folders: List<RailGroupFolder>) {
    nbt.setTag("RailGroupData", groups.map(RailGroup::writeToNBT).toNBTTagList())
    nbt.setTag("RailGroupFolderData", folders.map(RailGroupFolder::writeToNBT).toNBTTagList())
}

private fun Uuid.writeToNBT(): NBTTagString {
    return NBTTagString(this.toString())
}

private fun RailGroup.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setString("name", this.name)
    tag.setString("uuid", this.uuid.toString())

    railPosList.map(PosInt::writeToNBT)
        .toNBTTagList()
        .let { tag.setTag("railPosTagList", it) }

    rsPosList.map(PosIntWithKey::writeToNBT)
        .toNBTTagList()
        .let { tag.setTag("rsPosTagList", it) }

    nextRailGroupList.map(Uuid::writeToNBT)
        .toNBTTagList()
        .let { tag.setTag("nextRailGroupTagList", it) }

    displayPosList.map(PosInt::writeToNBT)
        .toNBTTagList()
        .let { tag.setTag("displayPosTagList", it) }

    switchSettings.map(SwitchSetting::writeToNBT)
        .toNBTTagList()
        .let { tag.setTag("switchSettingList", it) }

    folderUuid?.let { tag.setString("folderUuid", it.toString()) }

    return tag
}

private fun RailGroup.Companion.readFromNBT(nbt: NBTTagCompound): RailGroup {
    val uuid = Uuid.parse(nbt.getString("uuid"))
    val name = nbt.getString("name")

    val railPosList = nbt.getTagList("railPosTagList", 10)
        .toList()
        .map(PosInt::readFromNBT)
        .toMutableSet()

    val rsPosList = nbt.getTagList("rsPosTagList", 10)
        .toList()
        .map(PosIntWithKey::readFromNBT)
        .toMutableSet()

    val nextRailGroupList = nbt.getTagList("nextRailGroupTagList", 8)
        .toStringList()
        .map { Uuid.parse(it) }
        .toMutableSet()

    val displayPosList = nbt.getTagList("displayPosTagList", 10)
        .toList()
        .map(PosInt::readFromNBT)
        .toMutableSet()

    val switchSettings = nbt.getTagList("switchSettingList", 10)
        .toList()
        .map(SwitchSetting::readFromNBT)
        .toMutableSet()

    val folderUuid = if (nbt.hasKey("folderUuid")) Uuid.parse(nbt.getString("folderUuid")) else null

    return RailGroup(
        uuid,
        name,
        railPosList,
        rsPosList,
        nextRailGroupList,
        displayPosList,
        switchSettings,
        folderUuid = folderUuid
    )
}

private fun SwitchSetting.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setString("name", name)
    tag.setTag("settingMap", settingMap.map(SettingEntry::writeToNBT).toNBTTagList())
    tag.setTag("switchRsPos", switchRsPos.map(PosInt::writeToNBT).toNBTTagList())

    return tag
}

private fun SwitchSetting.Companion.readFromNBT(nbt: NBTTagCompound): SwitchSetting {
    val name = nbt.getString("name")

    val settingMap = nbt.getTagList("settingMap", 10)
        .toList()
        .map(SettingEntry::readFromNBT)
        .toSet()

    val switchRsPos = nbt.getTagList("switchRsPos", 10)
        .toList()
        .map(PosInt::readFromNBT)
        .toSet()

    return SwitchSetting(name, switchRsPos, settingMap)
}

private fun SettingEntry.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setString("key", key)
    tag.setBoolean("value", value)
    return tag
}

private fun SettingEntry.Companion.readFromNBT(nbt: NBTTagCompound): SettingEntry {
    val key = nbt.getString("key")
    val value = nbt.getBoolean("value")
    return SettingEntry(key, value)
}

private fun RailGroupFolder.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setString("uuid", uuid.toString())
    tag.setString("name", name)
    parentUuid?.let { tag.setString("parentUuid", it.toString()) }
    return tag
}

private fun RailGroupFolder.Companion.readFromNBT(tag: NBTTagCompound): RailGroupFolder {
    val uuid = Uuid.parse(tag.getString("uuid"))
    val name = tag.getString("name")
    val parentUuid = if (tag.hasKey("parentUuid")) Uuid.parse(tag.getString("parentUuid")) else null
    return RailGroupFolder(uuid, name, parentUuid)
}
