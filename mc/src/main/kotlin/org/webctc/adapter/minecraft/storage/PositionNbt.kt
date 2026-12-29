package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTTagCompound
import org.webctc.common.types.PosInt
import org.webctc.common.types.railgroup.PosIntWithKey

internal fun PosInt.Companion.readFromNBT(tag: NBTTagCompound): PosInt {
    val x = tag.getInteger("x")
    val y = tag.getInteger("y")
    val z = tag.getInteger("z")
    return PosInt(x, y, z)
}

internal fun PosInt.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setInteger("x", this.x)
    tag.setInteger("y", this.y)
    tag.setInteger("z", this.z)
    return tag
}

internal fun PosIntWithKey.Companion.readFromNBT(tag: NBTTagCompound): PosIntWithKey {
    val key = if (tag.hasKey("key")) tag.getString("key") else ""
    val x = tag.getInteger("x")
    val y = tag.getInteger("y")
    val z = tag.getInteger("z")
    return PosIntWithKey(x, y, z, key)
}

internal fun PosIntWithKey.writeToNBT(): NBTTagCompound {
    val tag = NBTTagCompound()
    tag.setInteger("x", this.x)
    tag.setInteger("y", this.y)
    tag.setInteger("z", this.z)
    this.key.takeIf { it.isNotEmpty() }?.let { tag.setString("key", it) }
    return tag
}