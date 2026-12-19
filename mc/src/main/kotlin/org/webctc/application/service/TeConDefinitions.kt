package org.webctc.application.service

import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.tecon.TeCon
import kotlin.uuid.Uuid

internal class TeConDefinitions {
    private var definitions = mutableMapOf<Uuid, TeCon>()

    fun definitions(): List<TeCon> = definitions.values.map { it.snapshot() }
    fun find(id: Uuid): TeCon? = definitions[id]?.snapshot()

    fun add(definition: TeCon): TeCon = definition.also { definitions[it.uuid] = it.snapshot() }

    fun update(id: Uuid, input: TeCon): Boolean {
        val stored = definitions[id] ?: return false
        stored.updateBy(input.snapshot())
        return true
    }

    fun remove(id: Uuid): Boolean = definitions.remove(id) != null
    fun forPersistence(): Map<Uuid, TeCon> = definitions.mapValues { (_, definition) -> definition.snapshot() }

    fun restore(values: Map<Uuid, TeCon>) {
        definitions = values.toMutableMap()
    }

    fun tick(control: TeConRuntimeService) = control.tick(definitions::get)

    // The existing Nashorn getTeCon contract returns the stored mutable object.
    fun legacyDefinition(id: Uuid): TeCon? = definitions[id]

    private fun TeCon.snapshot() = kotlinxJson.decodeFromString<TeCon>(kotlinxJson.encodeToString(this))
}
