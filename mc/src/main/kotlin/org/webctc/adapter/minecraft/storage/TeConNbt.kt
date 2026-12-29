package org.webctc.adapter.minecraft.storage

import kotlinx.serialization.PolymorphicSerializer
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagString
import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.shape.IShape
import kotlin.uuid.Uuid

internal fun readTeConDefinitions(nbt: NBTTagCompound): MutableMap<Uuid, TeCon> =
    nbt.getTagList("teConList", 10)
        .toList()
        .associate {
            val uuid = Uuid.parse(it.getString("uuid"))
            val teCon = if (it.hasKey("json")) {
                kotlinxJson.decodeFromString(TeCon.serializer(), it.getString("json"))
            } else {
                TeCon.readFromNBT(it.getCompoundTag("data"))
            }
            uuid to teCon
        }.toMutableMap()

internal fun writeTeConDefinitions(nbt: NBTTagCompound, definitions: Map<Uuid, TeCon>) {
    definitions
        .map {
            NBTTagCompound().apply {
                setString("uuid", it.key.toString())
                setTag("data", it.value.writeToNBT())
            }
        }.toNBTTagList()
        .let { nbt.setTag("teConList", it) }
}

private fun TeCon.writeToNBT(): NBTTagCompound {
    val nbt = NBTTagCompound()
    nbt.setString("uuid", this.uuid.toString())
    nbt.setString("name", this.name)
    this.parts.map {
        kotlinxJson.encodeToString(PolymorphicSerializer(IShape::class), it)
    }.map(::NBTTagString).toNBTTagList().let {
        nbt.setTag("parts", it)
    }
    return nbt
}

private fun TeCon.Companion.readFromNBT(nbt: NBTTagCompound): TeCon {
    val uuid = Uuid.parse(nbt.getString("uuid"))
    val name = nbt.getString("name")
    val parts = nbt.getTagList("parts", 8)
        .toStringList()
        .map { kotlinxJson.decodeFromString(PolymorphicSerializer(IShape::class), it) }
    return TeCon(uuid, name, parts)
}