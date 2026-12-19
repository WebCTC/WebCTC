package org.webctc.common.types.signal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.webctc.common.types.*

class AppliedSignalStatesBrowserTest : FunSpec({
    test("applies signal snapshots, metadata changes and removals in wire order") {
        val first = PosInt(12, 64, -3)
        val second = PosInt(12, 65, -3)
        val red = SignalData(first, 0f, 0, 1, "signal")
        val rotated = red.copy(rotation = 90f)
        val clear = rotated.copy(signalLevel = 2)
        val other = SignalData(second, 0f, 4, 1, "other")
        val map = AppliedStates<PosInt, SignalData>(null)
        val tecon = AppliedStates<PosInt, SignalData>(setOf(first, second))
        val snapshot = StateBatch("world", true, listOf(
            StateEntry(first, 8, red), StateEntry(second, 5, other)
        ))
        val update = StateBatch("world", false, listOf(
            StateEntry(first, 9, rotated), StateEntry(first, 10, clear), StateEntry(second, 6, null)
        ))
        val frames = listOf(snapshot, update).map { kotlinxJson.encodeToString(it) }

        for (viewer in listOf(map, tecon)) {
            viewer.subscription().cursors.isEmpty() shouldBe true
            viewer.apply(kotlinxJson.decodeFromString(frames[0]))
            viewer.valuesByKey() shouldBe mapOf(first to red, second to other)
            viewer.subscription().cursors.associate { it.key to it.seq } shouldBe mapOf(first to 8L, second to 5L)
            viewer.apply(kotlinxJson.decodeFromString(frames[1]))
            viewer.valuesByKey() shouldBe mapOf(first to clear)
            viewer.subscription().cursors.associate { it.key to it.seq } shouldBe mapOf(first to 10L, second to 6L)

            shouldThrow<IllegalArgumentException> {
                viewer.apply(update.copy(entries = listOf(
                    StateEntry(first, 11, red), StateEntry(second, 8, other)
                )))
            }
            viewer.subscription().cursors.associate { it.key to it.seq } shouldBe mapOf(first to 10L, second to 6L)
            viewer.apply(update)
            viewer.valuesByKey() shouldBe mapOf(first to clear)
        }
    }
})
