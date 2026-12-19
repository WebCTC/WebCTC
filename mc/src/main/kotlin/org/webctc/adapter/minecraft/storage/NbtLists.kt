package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTBase
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagList

internal fun List<NBTBase>.toNBTTagList(): NBTTagList {
    return NBTTagList().apply {
        this@toNBTTagList.forEach(::appendTag)
    }
}

internal fun NBTTagList.toList(): List<NBTTagCompound> {
    return (0 until this.tagCount()).map(::getCompoundTagAt)
}

internal fun NBTTagList.toStringList(): List<String> {
    return (0 until this.tagCount()).map(::getStringTagAt)
}
