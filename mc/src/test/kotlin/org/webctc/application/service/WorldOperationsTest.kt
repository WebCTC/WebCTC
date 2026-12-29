package org.webctc.application.service

import cpw.mods.fml.common.gameevent.TickEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.assertions.throwables.shouldThrow
import kotlinx.coroutines.CancellationException
import org.webctc.adapter.legacy.respondAndScheduleSave
import org.webctc.application.port.DefinitionSet
import io.kotest.matchers.shouldBe
import net.minecraft.block.Block
import net.minecraft.tileentity.TileEntity
import org.webctc.adapter.minecraft.ServerTickDispatcher
import org.webctc.adapter.minecraft.WebCTCEventHandler
import org.webctc.adapter.minecraft.WorldEventSource
import org.webctc.application.port.PositionToolPreparation
import org.webctc.application.port.RailGroupWorld
import org.webctc.application.port.WorldUpdateListener
import org.webctc.application.port.WorldStateSource
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData
import org.webctc.domain.PositionSelections
import org.webctc.domain.PositionTool
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.uuid.Uuid
import org.webctc.common.types.railgroup.*
import org.webctc.common.types.tecon.*
import org.webctc.common.types.tecon.operation.RedStoneOperation
import org.webctc.common.types.tecon.operation.ReserveOperation
import org.webctc.common.types.tecon.shape.DirectLeverSide
import org.webctc.common.types.tecon.shape.TeConLever

class WorldOperationsTest : FunSpec({
    test("Forge tick dispatches native capture and delivers legacy and GraphQL updates in order") {
        val events = mutableListOf<String>()
        val pos = PosInt(1, 64, 0)
        val rail = LargeRailData(pos, false, emptyList())
        val streams = WorldStateStreams()
        val native = object : WorldEventSource, WorldStateSource {
            override fun acceptsSignal(block: Block) = false
            override fun railCorePosition(tile: TileEntity?) = null
            override fun formations() = null.also { events += "formations" }
            override fun refreshRails(publish: (Map<PosInt, LargeRailData>, List<LargeRailData>) -> Unit) {
                events += "refresh rails"
                publish(mapOf(pos to rail), listOf(rail))
                events += "rails applied"
            }
            override fun refreshSignals() = emptyMap<PosInt, SignalData>().also {
                events += "refresh signals"
            }
        }
        val legacy = object : WorldUpdateListener {
            override fun rails(diff: List<LargeRailData>) {
                diff shouldBe listOf(rail)
                events += "legacy rails"
            }
            override fun signals() {
                events += "legacy signals"
            }
            override fun railGroups(states: Map<Uuid, RailGroupState>) {
                events += "legacy groups"
            }
            override fun position(player: Uuid, tool: PositionTool, position: PosInt, sent: () -> Unit) = false
        }
        val dispatcher = ServerTickDispatcher()
        val positions = PositionSelectionService(PositionSelections(), PositionToolPreparation { _, _, _ -> false })
        val groups = RailGroupRuntimeService(editorDefinitions(), RecordedRailWorld())
        val game = GameUpdateService(positions, groups, streams, {
            events += "TeCon"
            emptyMap()
        }, legacy, native)
        val handler = WebCTCEventHandler(game, dispatcher, native)
        fun tick(phase: TickEvent.Phase) = handler.onServerTick(TickEvent.ServerTickEvent(phase))
        repeat(9) {
            tick(TickEvent.Phase.START)
            tick(TickEvent.Phase.END)
        }
        events.clear()
        dispatcher.dispatch(EmptyCoroutineContext) { events += "queued" }
        tick(TickEvent.Phase.START)
        events shouldBe emptyList()
        tick(TickEvent.Phase.END)
        events shouldBe listOf(
            "queued", "refresh rails", "legacy rails", "rails applied", "refresh signals",
            "TeCon", "legacy signals", "legacy groups",
        )
        repeat(49) {
            tick(TickEvent.Phase.START)
            tick(TickEvent.Phase.END)
        }
        events.count { it == "formations" } shouldBe 0
        tick(TickEvent.Phase.START)
        tick(TickEvent.Phase.END)
        events.count { it == "formations" } shouldBe 1
    }

    test("removing a folder moves only its direct contents and schedules one save") {
        val root = RailGroupFolder(name = "root")
        val removed = RailGroupFolder(parentUuid = root.uuid)
        val child = RailGroupFolder(parentUuid = removed.uuid)
        val grandchild = RailGroupFolder(parentUuid = child.uuid)
        val directlyInRemoved = RailGroup(folderUuid = removed.uuid)
        val inChild = RailGroup(folderUuid = child.uuid)
        val definitions = RailGroupDefinitions(listOf(directlyInRemoved, inChild), listOf(root, removed, child, grandchild))
        val saves = mutableListOf<DefinitionSet>()
        val editor = editorDefinitions(definitions)
        val service = RailGroupService(editor, RailGroupRuntimeService(editor, RecordedRailWorld())) { saves += it }

        val change = requireNotNull(service.deleteFolder(removed.uuid))
        saves shouldBe emptyList()
        service.folder(child.uuid)?.parentUuid shouldBe root.uuid
        service.folder(grandchild.uuid)?.parentUuid shouldBe child.uuid
        service.find(directlyInRemoved.uuid)?.folderUuid shouldBe root.uuid
        service.find(inChild.uuid)?.folderUuid shouldBe child.uuid
        service.deleteFolder(removed.uuid) shouldBe null
        change.scheduleSave()
        service.deleteFolder(root.uuid)?.scheduleSave()
        service.folder(child.uuid)?.parentUuid shouldBe null
        saves shouldBe listOf(DefinitionSet.RAIL_GROUPS, DefinitionSet.RAIL_GROUPS)
    }

    test("legacy replies precede a tick save and a cancelled reply still schedules it") {
        val dispatcher = ServerTickDispatcher()
        val events = mutableListOf<String>()
        DefinitionChange(Unit) { events += "save" }.respondAndScheduleSave(dispatcher) {
            events += "respond"
            dispatcher.runPending()
            events shouldBe listOf("respond")
        }
        events shouldBe listOf("respond")
        dispatcher.runPending()
        events shouldBe listOf("respond", "save")

        shouldThrow<CancellationException> {
            DefinitionChange(Unit) { events += "save cancelled change" }.respondAndScheduleSave(dispatcher) {
                throw CancellationException("response interrupted")
            }
        }
        dispatcher.runPending()
        events.last() shouldBe "save cancelled change"
    }

    test("legacy rail group reader preserves the selected group after deletion") {
        val pos = PosInt(1, 64, 0)
        val group = RailGroup(railPosList = setOf(pos))
        val groups = RailGroupDefinitions(listOf(group))
        val world = RecordedRailWorld()
        val service = RailGroupRuntimeService(editorDefinitions(groups), world)
        val watch = requireNotNull(service.watchState(group.uuid))
        groups.removeGroup(group.uuid)
        world.occupied.add(pos)
        service.watchState(group.uuid) shouldBe null
        watch().trainOnRail shouldBe true
    }

    test("rail group updates use the stored order and apply displays, switches and redstone") {
        val rail = PosInt(1, 64, 0)
        val display = PosInt(2, 64, 0)
        val switch = PosInt(3, 64, 0)
        val indicator = PosInt(4, 64, 0)
        val ahead = RailGroup(signalLevel = 5)
        val group = RailGroup(
            railPosList = setOf(rail),
            displayPosList = setOf(display),
            nextRailGroupList = setOf(ahead.uuid),
            switchSettings = setOf(SwitchSetting(switchRsPos = setOf(switch), settingMap = setOf(SettingEntry("route", true)))),
            rsPosList = setOf(PosIntWithKey(indicator)),
        )
        val world = RecordedRailWorld()
        val service = RailGroupRuntimeService(editorDefinitions(RailGroupDefinitions(listOf(group, ahead))), world)
        service.reserve(arrayOf(group.uuid), "route") shouldBe true

        service.updateSignalsAndSwitches()

        world.effects.take(3) shouldBe listOf(
            "display" to (setOf(display) to 6),
            "redstone" to (setOf(switch) to true),
            "redstone" to (setOf(indicator) to false),
        )
        service.snapshot().getValue(group.uuid).reserved shouldBe true
    }

    test("TeCon requests and returns share rail reservations and apply world outputs") {
        val rail = PosInt(1, 64, 0)
        val routeLight = PosInt(2, 64, 0)
        val leverLight = PosInt(3, 64, 0)
        val group = RailGroup(railPosList = setOf(rail))
        val world = RecordedRailWorld()
        val railGroups = RailGroupRuntimeService(editorDefinitions(RailGroupDefinitions(listOf(group))), world)
        val service = TeConRuntimeService(railGroups, world)
        val lever = TeConLever(
            id = "lever",
            left = DirectLeverSide(
                TeConAction(
                    requireNoTrainToCancel = true,
                    operations = linkedSetOf(
                        ReserveOperation(RailGroupChain(linkedSetOf(group.uuid)), key = "route", reservedRedStonePosSet = setOf(routeLight)),
                        RedStoneOperation(setOf(leverLight)),
                    ),
                ),
            ),
        )
        val panel = TeCon(parts = listOf(lever))
        val request = TeConOperateRequest(lever.id, TeConLeverSide.L, actionType = TeConOperateActionType.REQUEST)
        val release = request.copy(actionType = TeConOperateActionType.RETURN)

        service.operate(panel, request, null).ok shouldBe true
        railGroups.isReserved(group.uuid, "route") shouldBe true
        world.effects.filter { it.second.first.isNotEmpty() }.map { it.second } shouldBe listOf(
            setOf(routeLight) to true,
            setOf(leverLight) to true,
        )

        world.occupied.add(rail)
        service.operate(panel, release, null).message shouldBe "Action is locked"
        world.occupied.clear()
        service.operate(panel, release, null).ok shouldBe true
        railGroups.isLocked(group.uuid) shouldBe false
        world.effects.filter { it.second.first.isNotEmpty() }.takeLast(2).map { it.second } shouldBe listOf(
            setOf(leverLight) to false,
            setOf(routeLight) to false,
        )
    }
})

private fun editorDefinitions(groups: RailGroupDefinitions = RailGroupDefinitions()) =
    EditorDefinitions(groups, WayPointDefinitions(), TeConDefinitions())

private class RecordedRailWorld : RailGroupWorld {
    val occupied = mutableSetOf<PosInt>()
    val effects = mutableListOf<Pair<String, Pair<Set<PosInt>, Any>>>()

    override fun isOccupied(positions: Set<PosInt>) = positions.any(occupied::contains)
    override fun isOccupiedInWorld(positions: Set<PosInt>) = isOccupied(positions)
    override fun hasSwitch(positions: Set<PosInt>) = false
    override fun isTurning(positions: Set<PosInt>) = false
    override fun trainName(positions: Set<PosInt>) = "train"
    override fun setRailSignal(positions: Set<PosInt>, level: Int) = Unit
    override fun refreshSwitchInputs(positions: Set<PosInt>) = Unit

    override fun updateSignalDisplays(positions: Set<PosInt>, level: Int) {
        effects += "display" to (positions to level)
    }

    override fun set(positions: Set<PosInt>, powered: Boolean) {
        effects += "redstone" to (positions to powered)
    }
}
