package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.WorldSavedData
import org.webctc.application.service.TeConDefinitions

class TeConData(mapName: String) : WorldSavedData(mapName) {
    internal val definitions = TeConDefinitions()

    override fun readFromNBT(nbt: NBTTagCompound) = definitions.restore(readTeConDefinitions(nbt))

    override fun writeToNBT(nbt: NBTTagCompound) = writeTeConDefinitions(nbt, definitions.forPersistence())
}
