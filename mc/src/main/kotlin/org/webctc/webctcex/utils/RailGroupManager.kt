package org.webctc.webctcex.utils

import org.webctc.bootstrap.NashornRuntime
import kotlin.uuid.Uuid

class RailGroupManager {
    companion object {
        @JvmStatic
        fun setSignal(uuid: String, signal: Int) {
            return NashornRuntime.railGroups.setSignal(Uuid.parse(uuid), signal)
        }

        @JvmStatic
        fun isTrainOnRail(uuid: String): Boolean {
            return NashornRuntime.railGroups.isOccupied(Uuid.parse(uuid))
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
        fun isReserved(uuid: String, key: String): Boolean {
            return NashornRuntime.railGroups.isReserved(Uuid.parse(uuid), key)
        }

        @JvmStatic
        fun isReserved(uuids: Array<String>, key: String): Boolean {
            return NashornRuntime.railGroups.isReserved(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @JvmStatic
        fun isLocked(uuid: String, key: String): Boolean {
            return NashornRuntime.railGroups.isLocked(Uuid.parse(uuid), key)
        }

        @JvmStatic
        fun isLocked(uuids: Array<String>, key: String): Boolean {
            return NashornRuntime.railGroups.isLocked(uuids.map { Uuid.parse(it) }.toTypedArray(), key)
        }

        @Deprecated("Use isTurning instead", ReplaceWith("isTurning(uuid)"))
        @JvmStatic
        fun isConverting(uuid: String): Boolean {
            return isTurning(uuid)
        }

        @JvmStatic
        fun isTurning(uuid: String): Boolean {
            return NashornRuntime.railGroups.isTurning(Uuid.parse(uuid))
        }

        @Deprecated("Use isTurning instead", ReplaceWith("isTurning(x, y, z)"))
        @JvmStatic
        fun isConverting(x: Int, y: Int, z: Int): Boolean {
            return isTurning(x, y, z)
        }

        @JvmStatic
        fun isTurning(x: Int, y: Int, z: Int): Boolean {
            return NashornRuntime.isTurningAt(x, y, z)
        }

        @JvmStatic
        fun getTrainName(uuid: String): String? {
            return NashornRuntime.railGroups.trainName(Uuid.parse(uuid))
        }
    }
}