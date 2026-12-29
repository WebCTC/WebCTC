package org.webctc.adapter.minecraft.storage

import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.WorldSavedData
import org.webctc.common.types.PosInt
import java.util.Collections
import kotlin.reflect.KClass

abstract class PosCacheData<T : Any>(mapName: String, private val clazz: KClass<T>) : WorldSavedData(mapName) {
    @Volatile
    private var values: Map<PosInt, T> = emptyMap()

    protected abstract val TAG_NAME: String

    internal fun snapshot(): Map<PosInt, T> = values

    /** Accepts the new snapshot, whose producer has finished building it. */
    internal fun replace(snapshot: Map<PosInt, T>) {
        values = Collections.unmodifiableMap(snapshot)
        markDirty()
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        val loaded = linkedMapOf<PosInt, T>()
        readJsonCache(nbt, TAG_NAME, clazz, { loaded }) { PosInt.readFromNBT(it.getCompoundTag("pos")) }
        values = Collections.unmodifiableMap(loaded)
    }

    override fun writeToNBT(nbt: NBTTagCompound) =
        writeJsonCache(nbt, TAG_NAME, clazz, values) { pos -> setTag("pos", pos.writeToNBT()) }
}
