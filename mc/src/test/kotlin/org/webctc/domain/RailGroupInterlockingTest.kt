package org.webctc.domain

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.webctc.common.types.PosInt
import org.webctc.common.types.railgroup.RailGroup
import kotlin.uuid.Uuid

class RailGroupInterlockingTest : FunSpec({
    test("a switch freezes reservation and an occupied tail stays locked on release") {
        val rail = PosInt(1, 0, 0)
        val first = RailGroup(railPosList = setOf(rail))
        val last = RailGroup()
        val conflict = RailGroup(railPosList = setOf(rail))
        val groups = listOf(first, last, conflict).associateBy { it.uuid }
        val occupied = mutableSetOf<Uuid>()
        val turning = mutableSetOf<Uuid>()
        val locks = RailGroupInterlocking(groups::get, { it.uuid in occupied }, { it.uuid == first.uuid }, turning::contains)
        val chain = arrayOf(first.uuid, last.uuid)

        locks.reserve(chain, "route") shouldBe true
        locks.isLocked(chain, "route") shouldBe true
        locks.isReserved(first.uuid, "route") shouldBe false
        locks.reserve(arrayOf(conflict.uuid), "other") shouldBe false

        repeat(20) { locks.updateLocks() }
        turning += first.uuid
        locks.isReserved(first.uuid, "route") shouldBe false
        turning.clear()
        locks.isReserved(chain, "route") shouldBe true

        occupied += last.uuid
        locks.release(chain, "route")
        locks.isLocked(first.uuid) shouldBe false
        locks.isLocked(last.uuid) shouldBe true
        locks.hasReleaseFlag(last.uuid) shouldBe true
        locks.unsafeRelease(last.uuid)
        locks.isLocked(last.uuid) shouldBe false
    }
})
