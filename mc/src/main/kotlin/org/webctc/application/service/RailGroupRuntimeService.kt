package org.webctc.application.service

import org.koin.core.annotation.Singleton
import org.webctc.application.port.RailGroupWorld
import org.webctc.common.types.PosInt
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.domain.RailGroupInterlocking
import kotlin.uuid.Uuid

@Singleton
internal class RailGroupRuntimeService(
    definitions: EditorDefinitions,
    private val world: RailGroupWorld,
) {
    private val definitions = definitions.railGroups
    private val interlocking = RailGroupInterlocking(
        ::find,
        { world.isOccupied(it.railPosList) },
        { world.hasSwitch(it.railPosList) },
        ::isTurning,
    )

    fun reserve(ids: Array<Uuid>, key: String) = interlocking.reserve(ids, key)
    fun release(ids: Array<Uuid>, key: String) = interlocking.release(ids, key)
    fun unsafeRelease(id: Uuid) = interlocking.unsafeRelease(id)
    fun unsafeRelease(ids: Array<Uuid>) = interlocking.unsafeRelease(ids)
    fun isReserved(id: Uuid) = interlocking.isReserved(id)
    fun isReserved(id: Uuid, key: String) = interlocking.isReserved(id, key)
    fun isReserved(ids: Array<Uuid>, key: String) = interlocking.isReserved(ids, key)
    fun isLocked(id: Uuid) = interlocking.isLocked(id)
    fun isLocked(id: Uuid, key: String) = interlocking.isLocked(id, key)
    fun isLocked(ids: Array<Uuid>, key: String) = interlocking.isLocked(ids, key)
    fun hasReleaseFlag(id: Uuid) = interlocking.hasReleaseFlag(id)
    fun getReservedKey(id: Uuid) = interlocking.getReservedKey(id)

    fun setSignal(id: Uuid, signal: Int) {
        find(id)?.let { world.setRailSignal(it.railPosList, signal) }
    }

    fun isOccupied(id: Uuid): Boolean = find(id)?.let { world.isOccupied(it.railPosList) } == true

    fun isTurning(id: Uuid): Boolean = find(id)?.let { world.isTurning(it.railPosList) } == true

    fun trainName(id: Uuid): String? =
        find(id)?.takeIf { world.isOccupied(it.railPosList) }?.let { world.trainName(it.railPosList) }

    fun state(group: RailGroup): RailGroupState {
        val occupied = world.isOccupied(group.railPosList)
        val reserved = interlocking.isReserved(group.uuid)
        val locked = interlocking.isLocked(group.uuid)
        val train = if (occupied) world.trainName(group.railPosList) else null
        return RailGroupState(group.uuid, locked, reserved, occupied, train)
    }

    // A legacy subscription retains its group for the fallback when the definition is deleted.
    fun watchState(id: Uuid): (() -> RailGroupState)? = find(id)?.let { group -> { state(group) } }

    fun groupsUsingRail(pos: PosInt): List<Uuid> =
        buildList {
            definitions.forEachGroup { if (pos in it.railPosList) add(it.uuid) }
        }

    fun snapshot(): Map<Uuid, RailGroupState> = buildMap {
        definitions.forEachGroup { put(it.uuid, state(it)) }
    }

    fun updateSignalsAndSwitches() {
        definitions.forEachGroup { group ->
            val occupied = world.isOccupied(group.railPosList)
            val precedingLevel = if (occupied) 0 else group.nextRailGroupList
                .mapNotNull(::find)
                .minOfOrNull { it.signalLevel } ?: 0
            group.signalLevel = (precedingLevel + 1).coerceAtMost(6)
            world.updateSignalDisplays(group.displayPosList, group.signalLevel)

            val reservedKey = interlocking.getReservedKey(group.uuid)
            group.switchSettings.forEach { setting ->
                val entry = setting.settingMap.find { it.key == reservedKey }
                if (entry != null) {
                    world.set(setting.switchRsPos, entry.value)
                } else if (occupied) {
                    world.refreshSwitchInputs(setting.switchRsPos)
                }
            }

            group.rsPosList.forEach {
                val powered = occupied || (it.key.isNotEmpty() && !interlocking.isReserved(group.uuid, it.key))
                world.set(setOf(it.toPosInt()), powered)
            }
        }
    }

    fun advanceTick() {
        definitions.forEachGroup {
            if (interlocking.hasReleaseFlag(it.uuid) &&
                (world.isOccupied(it.railPosList) || world.isOccupiedInWorld(it.railPosList))
            ) {
                interlocking.unsafeRelease(it.uuid)
            }
        }
        interlocking.updateLocks()
    }

    private fun find(id: Uuid): RailGroup? = definitions.groupForRuntime(id)
}
