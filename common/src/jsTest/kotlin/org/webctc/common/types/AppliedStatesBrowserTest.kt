package org.webctc.common.types

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.webctc.common.types.trains.FormationState

class AppliedStatesBrowserTest : FunSpec({
    test("map formation cursor keeps large ids across wire frames") {
        val id = 9_007_199_254_740_993L
        val formation = FormationState(id, 2, null, "", 0f)
        val applied = AppliedStates<Long, FormationState>(null)
        val snapshot = StateBatch("world", true, listOf(StateEntry(id, 0, formation)))
        applied.apply(kotlinxJson.decodeFromString(kotlinxJson.encodeToString(snapshot)))
        applied.valuesByKey() shouldBe mapOf(id to formation)

        val cursor = kotlinxJson.decodeFromString<StateSubscription<Long>>(
            kotlinxJson.encodeToString(applied.subscription())
        )
        cursor.cursors shouldBe listOf(StateCursor(id, 0))
        val removal = StateBatch("world", false, listOf(StateEntry<Long, FormationState>(id, 1, null)))
        applied.apply(kotlinxJson.decodeFromString(kotlinxJson.encodeToString(removal)))
        applied.valuesByKey().shouldBeEmpty()
    }

    test("all keys can appear and disappear without advancing an invalid batch") {
        val applied = AppliedStates<String, Int>(null)
        applied.apply(StateBatch("world", true, listOf(StateEntry("a", 0, 1))))
        shouldThrow<IllegalArgumentException> {
            applied.apply(StateBatch("world", false, listOf(StateEntry("a", 1, 2), StateEntry("b", 2, 3))))
        }
        applied.subscription().cursors shouldBe listOf(StateCursor("a", 0L))
        applied.valuesByKey() shouldBe mapOf("a" to 1)

        val changes = applied.apply(StateBatch("world", false, listOf(
            StateEntry("a", 0, 99), StateEntry("a", 1, null), StateEntry("b", 1, 3),
        )))
        changes.toList() shouldBe listOf(StateEntry("a", 1, null), StateEntry("b", 1, 3))
        applied.subscription().cursors shouldBe listOf(StateCursor("a", 1L), StateCursor("b", 1L))
        applied.valuesByKey() shouldBe mapOf("b" to 3)
    }
})
