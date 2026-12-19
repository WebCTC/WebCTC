package org.webctc.adapter.minecraft.storage

import net.minecraft.world.World
import net.minecraft.world.WorldSavedData

internal inline fun <reified T : WorldSavedData> loadSavedData(world: World, key: String, create: (String) -> T): T {
    val existing = world.mapStorage.loadData(T::class.java, key)
    return if (existing == null) create(key).also { world.mapStorage.setData(key, it) } else existing as T
}
