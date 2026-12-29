package org.webctc.adapter.minecraft.storage

import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.serializer
import net.minecraft.nbt.NBTTagCompound
import org.webctc.common.types.kotlinxJson
import kotlin.reflect.KClass

@OptIn(InternalSerializationApi::class)
internal fun <K, T : Any> readJsonCache(
    nbt: NBTTagCompound,
    tagName: String,
    type: KClass<T>,
    cache: () -> MutableMap<K, T>,
    readKey: (NBTTagCompound) -> K,
) {
    cache().clear()
    nbt.getTagList(tagName, 10).toList().forEach { tag ->
        val key = readKey(tag)
        val value = kotlinxJson.decodeFromString(type.serializer(), tag.getString("json"))
        cache()[key] = value
    }
}

@OptIn(InternalSerializationApi::class)
internal fun <K, T : Any> writeJsonCache(
    nbt: NBTTagCompound,
    tagName: String,
    type: KClass<T>,
    cache: Map<K, T>,
    writeKey: NBTTagCompound.(K) -> Unit,
) {
    val tags = cache.map { (key, value) ->
        NBTTagCompound().apply {
            writeKey(key)
            setString("json", kotlinxJson.encodeToString(type.serializer(), value))
        }
    }
    nbt.setTag(tagName, tags.toNBTTagList())
}
