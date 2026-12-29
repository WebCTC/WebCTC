package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.WorldSavedData
import org.webctc.application.service.WayPointDefinitions
import org.webctc.common.types.waypoint.WayPoint

class WayPointCacheData(mapName: String) : WorldSavedData(mapName) {
    internal val definitions = WayPointDefinitions()

    override fun readFromNBT(nbt: NBTTagCompound) {
        val loaded = linkedMapOf<String, WayPoint>()
        readJsonCache(nbt, "WayPointCache", WayPoint::class, { loaded }) { it.getString("pos") }
        definitions.restore(loaded)
    }

    override fun writeToNBT(nbt: NBTTagCompound) =
        writeJsonCache(nbt, "WayPointCache", WayPoint::class, definitions.forPersistence()) { setString("pos", it) }
}
