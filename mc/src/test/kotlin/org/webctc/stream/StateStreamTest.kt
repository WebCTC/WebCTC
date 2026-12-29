package org.webctc.stream

import com.apollographql.apollo.api.Optional
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import org.webctc.adapter.graphql.input.PositionSubscription
import org.webctc.adapter.graphql.resolver.Subscription
import org.webctc.application.service.WorldStateStreams
import org.webctc.domain.StateStream
import org.webctc.domain.PositionSelections
import org.webctc.domain.PositionTool
import org.webctc.domain.stateBatches

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.webctc.common.types.*
import org.webctc.common.types.rail.LargeRailData
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class StateStreamTest : FunSpec({
    test("rail frames finish the captured snapshot before replaying changes") {
        val streams = WorldStateStreams()
        val resolver = Subscription(testServerApplication(streams).koin.get(), streams)
        val request = PositionSubscription(Optional.Absent, Optional.Absent, emptyList())
        val rails = (0..256).associate { x ->
            val position = PosInt(x, 64, 0)
            position to LargeRailData(position, railMaps = emptyList())
        }
        streams.railStateStream.reset(rails)
        resolver.rails(request).first().entries.size shouldBe 257

        val occupied = PosInt(0, 64, 0)
        val removed = PosInt(256, 64, 0)
        val frames = withTimeout(5_000) {
            resolver.railFrames(request).onEach { frame ->
                if (frame.snapshotOffset == 0) {
                    val changed = rails.getValue(occupied).copy(isTrainOnRail = true)
                    streams.railStateStream.publish(rails - removed + (occupied to changed))
                }
            }.take(3).toList()
        }

        frames.map { it.snapshotOffset } shouldBe listOf(0, 256, null)
        frames.map { it.snapshotComplete } shouldBe listOf(false, true, false)
        frames.map { it.entries.size } shouldBe listOf(256, 1, 2)
        frames[0].entries.first().value?.isTrainOnRail shouldBe false
        frames[1].entries.single().value shouldNotBe null
        frames[2].entries.map { it.seq } shouldBe listOf(1L, 1L)
        frames[2].entries.map { it.value?.isTrainOnRail } shouldBe listOf(true, null)
        frames.map { it.epoch }.distinct().size shouldBe 1

        streams.railStateStream.reset(emptyMap())
        val empty = resolver.railFrames(request).first()
        empty.snapshotOffset shouldBe 0
        empty.snapshotComplete.shouldBeTrue()
        empty.entries.shouldBeEmpty()
    }

    test("independent cursors and bounded history across keys") {
        val stream = StateStream<String, Int>(historyCapacity = 2)
        stream.reset(mapOf("a" to 1))
        val request = StateSubscription<String>()
        val (firstWake, firstSnapshot) = stream.subscribe(request)
        val (secondWake, secondSnapshot) = stream.subscribe(request)
        secondSnapshot shouldBe firstSnapshot
        val applied = AppliedStates<String, Int>(null)
        applied.apply(firstSnapshot!!)

        stream.publish(mapOf("a" to 2, "b" to 5))
        firstWake.tryReceive().isSuccess.shouldBeTrue()
        secondWake.tryReceive().isSuccess.shouldBeTrue()
        val original = applied.subscription()
        val changes = stream.read(null, original.epoch, original.cursors.associate { it.key to it.seq })!!
        changes.snapshot.shouldBeFalse()
        changes.entries shouldBe listOf(StateEntry("a", 1, 2), StateEntry("b", 1, 5))
        applied.apply(changes)

        stream.publish(emptyMap())
        val snapshot = stream.read(null, original.epoch, original.cursors.associate { it.key to it.seq })!!
        snapshot.snapshot.shouldBeTrue()
        applied.apply(snapshot)
        applied.valuesByKey().shouldBeEmpty()

        stream.publish(mapOf("a" to 7))
        val current = applied.subscription()
        val reappeared = stream.read(null, current.epoch, current.cursors.associate { it.key to it.seq })!!
        reappeared.snapshot.shouldBeFalse()
        reappeared.entries shouldBe listOf(StateEntry("a", 3, 7))
        stream.unsubscribe(firstWake)
        stream.unsubscribe(secondWake)
    }

    test("replay preserves interleaved history and falls back if a subscribed key has a gap") {
        val stream = StateStream<String, Int>(historyCapacity = 3)
        stream.reset(linkedMapOf("a" to 0, "b" to 0))
        val epoch = stream.read(null, null, emptyMap())!!.epoch
        val cursors = mapOf("a" to 0L, "b" to 0L)

        stream.publish(mapOf("a" to 1, "b" to 0))
        stream.publish(mapOf("a" to 1, "b" to 1))
        stream.publish(mapOf("a" to 2, "b" to 1))
        stream.read(null, epoch, cursors) shouldBe StateBatch(
            epoch, false, listOf(StateEntry("a", 1, 1), StateEntry("b", 1, 1), StateEntry("a", 2, 2)),
        )

        stream.publish(mapOf("a" to 2, "b" to 2))
        stream.read(null, epoch, cursors) shouldBe StateBatch(
            epoch, true, listOf(StateEntry("a", 2, 2), StateEntry("b", 2, 2)),
        )
        stream.read(setOf("b"), epoch, cursors) shouldBe StateBatch(
            epoch, false, listOf(StateEntry("b", 1, 1), StateEntry("b", 2, 2)),
        )
    }

    test("seeded and explicitly subscribed keys require valid baseline cursors") {
        val stream = StateStream<String, Int>()
        stream.reset(mapOf("seeded" to 1))
        val snapshot = stream.read(null, null, emptyMap())!!
        val epoch = snapshot.epoch

        stream.read(null, epoch, emptyMap()) shouldBe snapshot
        stream.read(null, epoch, mapOf("seeded" to -1L)) shouldBe snapshot
        stream.read(null, epoch, mapOf("seeded" to 1L)) shouldBe snapshot
        stream.read(null, epoch, mapOf("seeded" to 0L)) shouldBe null

        val keys = setOf("absent")
        stream.read(keys, epoch, emptyMap()) shouldBe StateBatch(
            epoch, true, listOf(StateEntry<String, Int>("absent", 0, null)),
        )
        stream.read(keys, epoch, mapOf("absent" to 0L)) shouldBe null
    }

    test("a position selection expires only after the last connection closes") {
        var time = 0L
        var preparations = 0
        val selections = PositionSelections { time }
        val player = Uuid.random()
        val tool = PositionTool.BLOCK
        val request = PositionSelectionRequest(Uuid.random(), StateSubscription())
        val prepare = {
            preparations++
            true
        }
        selections.start(player, tool, request.selectionId, prepare).shouldBeTrue()
        selections.start(player, tool, request.selectionId, prepare).shouldBeTrue()
        val first = selections.open(player, tool, request, prepare)!!
        val second = selections.open(player, tool, request, prepare)!!
        second shouldBe first
        preparations shouldBe 1

        selections.close(first)
        time += 5.minutes.inWholeNanoseconds
        val pos = PosInt(1, 2, 3)
        selections.publish(player, tool, pos).shouldBeTrue()

        selections.close(second)
        time += 5.minutes.inWholeNanoseconds
        selections.publish(player, tool, pos).shouldBeFalse()
        second.stream.read(null, null, emptyMap())!!.entries shouldBe listOf(StateEntry(pos, 1, 1L))
        selections.start(player, tool, request.selectionId, prepare).shouldBeTrue()
        preparations shouldBe 2
    }

    test("expired position draft resnapshots without preparing the tool again") {
        var time = 0L
        val selections = PositionSelections { time }
        val player = Uuid.random()
        val tool = PositionTool.BLOCK
        val request = PositionSelectionRequest(Uuid.random(), StateSubscription())
        val selection = selections.open(player, tool, request) { true }!!
        val initial = selection.stream.read(null, null, emptyMap())!!
        val pos = PosInt(1, 2, 3)
        selections.publish(player, tool, pos)
        selections.close(selection)
        time += 6.minutes.inWholeNanoseconds

        val resume = request.copy(state = StateSubscription(epoch = initial.epoch))
        val recovered = selections.open(player, tool, resume) { error("tool preparation would be replayed") }!!
        val snapshot = recovered.stream.read(null, initial.epoch, emptyMap())!!
        snapshot.epoch shouldNotBe initial.epoch
        snapshot.snapshot.shouldBeTrue()
        snapshot.entries.shouldBeEmpty()
        selections.publish(player, tool, pos).shouldBeTrue()
        recovered.stream.read(null, snapshot.epoch, emptyMap())!!.entries shouldBe listOf(StateEntry(pos, 1, 1L))
        selections.close(recovered)
    }

    test("late reconnect does not replace the newer draft") {
        var time = 0L
        val selections = PositionSelections { time }
        val player = Uuid.random()
        val tool = PositionTool.SIGNAL
        val first = PositionSelectionRequest(Uuid.random(), StateSubscription())
        val earlier = selections.open(player, tool, first) { true }!!
        val epoch = earlier.stream.read(null, null, emptyMap())!!.epoch
        selections.close(earlier)
        time += 6.minutes.inWholeNanoseconds
        val latest = selections.open(player, tool, first.copy(selectionId = Uuid.random())) { true }!!
        val late = first.copy(state = StateSubscription(epoch = epoch))
        val resumed = selections.open(player, tool, late) { error("tool preparation would be replayed") }!!
        val clicked = PosInt(1, 2, 3)
        selections.publish(player, tool, clicked).shouldBeTrue()
        resumed.stream.read(null, null, emptyMap())!!.entries.shouldBeEmpty()
        latest.stream.read(null, null, emptyMap())!!.entries shouldBe listOf(StateEntry(clicked, 1, 1L))
    }
})
