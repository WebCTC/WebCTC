package org.webctc.domain

import org.webctc.common.types.railgroup.Lock
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupChain
import kotlin.uuid.Uuid

internal class RailGroupInterlocking(
    private val findRailGroup: (Uuid) -> RailGroup?,
    private val isOccupied: (RailGroup) -> Boolean,
    private val hasSwitch: (RailGroup) -> Boolean,
    private val isTurning: (Uuid) -> Boolean,
) {
    private val lockList = mutableMapOf<Uuid, Lock>()
    private val rgcc = mutableSetOf<RailGroupChain>()

    fun hasReleaseFlag(uuid: Uuid): Boolean {
        return lockList[uuid]?.releaseFlag == true
    }

    fun reserve(uuids: Array<Uuid>, key: String): Boolean {
        val railGroupChain = RailGroupChain(linkedSetOf(*uuids), key)

        if (!canLock(railGroupChain, key)) {
            return false
        }

        lock(railGroupChain)
        rgcc += railGroupChain
        return true
    }

    fun release(uuids: Array<Uuid>, key: String) {
        val railGroupChain = RailGroupChain(linkedSetOf(*uuids), key)
        if (railGroupChain in rgcc) {
            rgcc -= railGroupChain
            releaseLocks(railGroupChain)
        }
    }

    fun unsafeRelease(uuid: Uuid) {
        lockList -= uuid
    }

    fun unsafeRelease(uuids: Array<Uuid>) {
        lockList -= uuids.toSet()
    }

    fun isLocked(uuid: Uuid): Boolean {
        return lockList[uuid] != null
    }

    fun isLocked(uuid: Uuid, key: String): Boolean {
        return lockList[uuid]?.key == key
    }

    fun isLocked(uuids: Array<Uuid>, key: String): Boolean {
        return uuids.all { isLocked(it, key) }
    }

    fun isReserved(uuid: Uuid): Boolean {
        val lock = lockList[uuid]
        return lock != null && lock.frozenTime == 0 && !isTurning(uuid)
    }

    fun isReserved(uuid: Uuid, key: String): Boolean {
        val lock = lockList[uuid]
        return lock?.key == key && lock.frozenTime == 0 && !isTurning(uuid)
    }

    fun isReserved(uuids: Array<Uuid>, key: String): Boolean {
        return uuids.all { isReserved(it, key) }
    }

    fun getReservedKey(uuid: Uuid): String? {
        return lockList[uuid]?.key
    }

    fun updateLocks() {
        lockList.values.forEach {
            if (it.frozenTime > 0) {
                it.frozenTime--
            }
        }
    }

    private fun canLock(chain: RailGroupChain, key: String): Boolean {
        return chain.chain.mapNotNull(findRailGroup).all { canLock(it, key) }
    }

    private fun lock(chain: RailGroupChain) {
        chain.chain.mapNotNull(findRailGroup).forEach {
            val hasSwitch = hasSwitch(it)
            val isKeyEquals = lockList[it.uuid]?.key == chain.key
            val finishFrozen = isKeyEquals && lockList[it.uuid]?.frozenTime == 0
            val frozenTime =
                if (hasSwitch) (if (isKeyEquals) lockList[it.uuid]!!.frozenTime else 20) else 0
            lockList[it.uuid] = Lock(chain.key, frozenTime)
        }
    }

    private fun releaseLocks(chain: RailGroupChain) {
        val railGroups = chain.chain.mapNotNull(findRailGroup)
        val freeRGs = railGroups.indexOfFirst { isOccupied(it) }
        if (freeRGs == -1) {
            railGroups.forEach {
                lockList -= it.uuid
            }
        } else {
            railGroups.subList(0, freeRGs).forEach {
                lockList -= it.uuid
            }
            railGroups.subList(freeRGs, railGroups.size).forEach {
                lockList[it.uuid]?.releaseFlag = true
            }
        }
    }

    private fun canLock(group: RailGroup, key: String): Boolean {
        val isTrainOnRail = isOccupied(group)
        val isReserved = group.uuid in lockList && lockList[group.uuid]!!.key != key
        val isLocked = lockList
            .filterValues { it.key != key }
            .keys
            .mapNotNull(findRailGroup)
            .any { it.railPosList.any { pos -> pos in group.railPosList } }
        return !(isTrainOnRail || isReserved || isLocked)
    }
}
