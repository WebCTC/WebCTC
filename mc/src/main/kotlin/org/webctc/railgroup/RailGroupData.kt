package org.webctc.railgroup

import org.webctc.bootstrap.NashornRuntime
import org.webctc.application.service.RailGroupDefinitions
import org.webctc.adapter.minecraft.storage.readRailGroups
import org.webctc.adapter.minecraft.storage.writeRailGroups
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.WorldSavedData
import kotlin.uuid.Uuid

class RailGroupData(mapName: String) : WorldSavedData(mapName) {
    internal val definitions = RailGroupDefinitions()

    override fun readFromNBT(nbt: NBTTagCompound) = readRailGroups(nbt, definitions)

    override fun writeToNBT(nbt: NBTTagCompound) = writeRailGroups(nbt, definitions.groups(), definitions.folders())

    companion object {
        @JvmStatic
        fun setSignal(uuid: String, signal: Int) {
            NashornRuntime.railGroups.setSignal(Uuid.parse(uuid), signal)
        }

        @JvmStatic
        fun isTrainOnRail(uuid: String): Boolean {
            return NashornRuntime.railGroups.isOccupied(Uuid.parse(uuid))
        }

        @JvmStatic
        fun hasReleaseFlag(uuid: String): Boolean {
            return NashornRuntime.railGroups.hasReleaseFlag(Uuid.parse(uuid))
        }

        @JvmStatic
        fun reserve(uuids: Array<String>, key: String): Boolean {
            return NashornRuntime.railGroups.reserve(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @JvmStatic
        fun release(uuids: Array<String>, key: String) {
            NashornRuntime.railGroups.release(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @JvmStatic
        fun unsafeRelease(uuid: String) {
            NashornRuntime.railGroups.unsafeRelease(Uuid.parse(uuid))
        }

        @JvmStatic
        fun unsafeRelease(uuids: Array<String>) {
            NashornRuntime.railGroups.unsafeRelease(uuids.map { Uuid.parse(it) }.toTypedArray())
        }

        @JvmStatic
        fun isLocked(uuid: String): Boolean {
            return NashornRuntime.railGroups.isLocked(Uuid.parse(uuid))
        }

        @JvmStatic
        fun isLocked(uuid: String, key: String): Boolean {
            return NashornRuntime.railGroups.isLocked(Uuid.parse(uuid), key)
        }

        @JvmStatic
        fun isLocked(uuids: Array<String>, key: String): Boolean {
            return NashornRuntime.railGroups.isLocked(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @JvmStatic
        fun isReserved(uuid: String): Boolean {
            return NashornRuntime.railGroups.isReserved(Uuid.parse(uuid))
        }

        @JvmStatic
        fun isReserved(uuid: String, key: String): Boolean {
            return NashornRuntime.railGroups.isReserved(Uuid.parse(uuid), key)
        }

        @JvmStatic
        fun isReserved(uuids: Array<String>, key: String): Boolean {
            return NashornRuntime.railGroups.isReserved(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @JvmStatic
        fun isTurning(uuid: String): Boolean {
            return NashornRuntime.railGroups.isTurning(Uuid.parse(uuid))
        }

        @JvmStatic
        fun getReservedKey(uuid: String): String? {
            return NashornRuntime.railGroups.getReservedKey(Uuid.parse(uuid))
        }
    }
}