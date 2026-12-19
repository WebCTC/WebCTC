package org.webctc.stream

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.cookies.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.webctc.adapter.http.auth.UserSession
import org.webctc.adapter.legacy.LegacyWorldUpdates
import org.webctc.adapter.legacy.LegacyPositionSockets
import org.webctc.application.service.WorldStateStreams
import org.webctc.domain.PositionTool
import org.webctc.domain.PositionSelections
import org.webctc.adapter.http.installWebCTCServerPlugins
import org.webctc.adapter.minecraft.storage.SignalCacheData
import org.webctc.common.types.*
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.rail.NeighborPos
import org.webctc.common.types.rail.RailMapData
import org.webctc.common.types.rail.WebCTCRailPosition
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.trains.ControlCarState
import org.webctc.common.types.trains.FormationState
import org.webctc.railgroup.RailGroupData
import org.webctc.bootstrap.serverRoutes
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.uuid.Uuid

class WorldStateWebSocketTest : FunSpec() {
    private val streams = WorldStateStreams()
    private val railGroups = RailGroupData("test-rail-groups")
    private val signals = SignalCacheData("test-signals")
    private val pos = PosInt(12, 64, 0)
    private val other = PosInt(13, 64, 0)
    private val player = Uuid.random()
    private lateinit var legacyUpdates: LegacyWorldUpdates
    private lateinit var legacyPositions: LegacyPositionSockets
    private lateinit var positionSelections: PositionSelections
    private val preparations = ConcurrentLinkedQueue<Pair<PositionTool, Boolean>>()

    init {
        test("completes only the requested graphql subscription") {
            val rail = LargeRailData(pos, railMaps = emptyList())
            val signal = SignalData(pos, 0f, 1, 1, "signal")
            streams.railStateStream.reset(mapOf(pos to rail))
            streams.signalStateStream.reset(mapOf(pos to signal))
            withServer { client, base ->
                client.graphSocket(base) {
                    val request = kotlinxJson.encodeToJsonElement(StateSubscription.serializer(PosInt.serializer()), StateSubscription())
                    graphOperation("rail", StateSubscriptionField.RAILS.operation(request))
                    graphOperation("signal", GraphOperation("subscription { signals(request: {}) { snapshot } }"))
                    val initial = listOf(graphRead(), graphRead())
                    initial.map { it.id }.toSet() shouldBe setOf("rail", "signal")
                    initial.all { it.type == "next" }.shouldBeTrue()
                    val signalResult = initial.single { it.id == "signal" }.payload!!.jsonObject
                    signalResult.getValue("data").jsonObject.getValue("signals").jsonObject.keys shouldBe setOf("snapshot")

                    val unexpected = withTimeoutOrNull(1_200) { incoming.receiveCatching() }
                    withClue("Unexpected message or socket close after initial results") { unexpected.shouldBeNull() }
                    graphSend(GraphSocketMessage("complete", "signal"))
                    graphSend(GraphSocketMessage("ping"))
                    graphRead().type shouldBe "pong"
                    streams.signalStateStream.publish(mapOf(pos to signal.copy(signalLevel = 2)))
                    val changed = rail.copy(turning = true)
                    streams.railStateStream.publish(mapOf(pos to changed))
                    val update = graphRead()
                    update.id shouldBe "rail"
                    decodeGraphResult<StateBatch<PosInt, LargeRailData>>(update, "rails").entries shouldBe
                        listOf(StateEntry(pos, 1, changed))
                }
            }
        }

        test("rejects foreign origins and anonymous position mutations") {
            withServer { client, base ->
                client.webSocket("$base/graphql", {
                    header(HttpHeaders.SecWebSocketProtocol, GRAPHQL_WS_PROTOCOL)
                    header(HttpHeaders.Origin, "https://other.invalid")
                }) {
                    closeReason.await() shouldBe CloseReason(4403, "Origin forbidden")
                }
                client.graphSocket(base) {
                    graphOperation("start", startPositionSelection(Uuid.random().toString(), "BLOCK"))
                    val message = graphRead()
                    message.id shouldBe "start"
                    message.payload.toString() shouldContain "Authentication required"
                    graphRead() shouldBe GraphSocketMessage("complete", "start")
                    graphOperation("query", GraphOperation("{ subscriptionService }"))
                    graphRead().type shouldBe "next"
                    graphRead() shouldBe GraphSocketMessage("complete", "query")
                }
                preparations.shouldBeEmpty()
            }
        }

        test("map signals resume metadata and level changes and remove signals") {
            val initial = SignalData(pos, 0f, 0, 1, "signal")
            val rotated = initial.copy(rotation = 90f)
            val changedLevel = rotated.copy(signalLevel = 1)
            val second = SignalData(other, 0f, 3, 1, "other")
            signals.replace(mapOf(pos to initial, other to second))
            streams.signalStateStream.reset(signals.snapshot())
            withServer { client, base ->
                val path = "$base/api/signals"
                val http = client.get(path.replaceFirst("ws:", "http:")).bodyAsText()
                kotlinxJson.decodeFromString<List<SignalData>>(http) shouldBe listOf(initial, second)
                kotlinxJson.parseToJsonElement(http).jsonArray.first().jsonObject.keys shouldBe
                    setOf("pos", "rotation", "signalLevel", "blockDirection", "modelName")
                val packed = client.get("${path.replaceFirst("ws:", "http:")}/${other.toLong()}").bodyAsText()
                kotlinxJson.decodeFromString<SignalData>(packed) shouldBe second
                val applied = AppliedStates<PosInt, SignalData>(null)
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    val snapshot = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    snapshot.snapshot.shouldBeTrue()
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe mapOf(pos to initial, other to second)
                    streams.signalStateStream.publish(mapOf(pos to rotated, other to second))
                    val live = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    live.entries shouldBe listOf(StateEntry(pos, 1, rotated))
                    applied.apply(live)
                }
                streams.signalStateStream.publish(mapOf(pos to changedLevel))
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    val replay = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    replay.snapshot.shouldBeFalse()
                    replay.entries shouldBe listOf(StateEntry(pos, 2, changedLevel), StateEntry(other, 1, null))
                    applied.apply(replay)
                    applied.valuesByKey() shouldBe mapOf(pos to changedLevel)
                    streams.signalStateStream.publish(mapOf(pos to initial))
                    graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS).entries shouldBe
                        listOf(StateEntry(pos, 3, initial))
                }
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, StateSubscription(keys = setOf(other)))
                    val snapshot = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    snapshot.snapshot.shouldBeTrue()
                    snapshot.entries shouldBe listOf(StateEntry<PosInt, SignalData>(other, 1, null))
                }
            }
        }

        test("map formations resume movement and removal with the same id") {
            val id = 9_007_199_254_740_993L
            val car = ControlCarState(PosDouble(1.0, 2.0, 3.0), "Express", "driver", false)
            val initial = FormationState(id, 2, car, "driver", 0f)
            val moved = initial.copy(controlCar = car.copy(pos = PosDouble(2.0, 2.0, 3.0)), speed = 1f)
            val doorsOpen = moved.copy(controlCar = car.copy(pos = PosDouble(2.0, 2.0, 3.0), doorOpen = true))
            streams.formationStateStream.reset(mapOf(id to initial))
            withServer { client, base ->
                val applied = AppliedStates<Long, FormationState>(null)
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.FORMATIONS, applied.subscription())
                    val snapshot = graphNext<StateBatch<Long, FormationState>>(StateSubscriptionField.FORMATIONS)
                    snapshot.snapshot.shouldBeTrue()
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe mapOf(id to initial)
                    streams.formationStateStream.publish(mapOf(id to initial.copy()))
                    streams.formationStateStream.publish(mapOf(id to moved))
                    val live = graphNext<StateBatch<Long, FormationState>>(StateSubscriptionField.FORMATIONS)
                    live.entries shouldBe listOf(StateEntry(id, 1, moved))
                    applied.apply(live)
                }
                streams.formationStateStream.publish(mapOf(id to doorsOpen))
                streams.formationStateStream.publish(emptyMap())
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.FORMATIONS, applied.subscription())
                    val replay = graphNext<StateBatch<Long, FormationState>>(StateSubscriptionField.FORMATIONS)
                    replay.snapshot.shouldBeFalse()
                    replay.entries shouldBe listOf(StateEntry(id, 2, doorsOpen), StateEntry(id, 3, null))
                    applied.apply(replay)
                    applied.valuesByKey().shouldBeEmpty()
                    val withoutControlCar = initial.copy(controlCar = null)
                    streams.formationStateStream.publish(mapOf(id to withoutControlCar))
                    graphNext<StateBatch<Long, FormationState>>(StateSubscriptionField.FORMATIONS).entries shouldBe
                        listOf(StateEntry(id, 4, withoutControlCar))
                }
            }
        }

        test("rails snapshot replay removal and legacy payload") {
            val start = WebCTCRailPosition(pos.x, pos.y, pos.z, 0, 0, 0, 12.25, 64.0, 0.0)
            val end = start.copy(blockX = other.x, posX = 13.25)
            val rail = LargeRailData(pos, railMaps = listOf(RailMapData(start, end, 1.0, NeighborPos(pos, other))))
            val occupied = rail.copy(isTrainOnRail = true)
            val turning = rail.copy(turning = true)
            val second = LargeRailData(other, railMaps = emptyList())
            streams.railStateStream.reset(mapOf(pos to rail))
            withServer { client, base ->
                val url = "$base/api/rails/ws"
                val applied = AppliedStates<PosInt, LargeRailData>(null)
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAILS, applied.subscription())
                    val rawSnapshot = incoming.receive() as Frame.Text
                    streams.railStateStream.publish(mapOf(pos to occupied, other to second))
                    val snapshot = decodeGraphFrame<StateBatch<PosInt, GraphRail>>(rawSnapshot.readText(), StateSubscriptionField.RAILS).toDomainRails()
                    snapshot.snapshot.shouldBeTrue()
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe mapOf(pos to rail)
                    val live = graphNext<StateBatch<PosInt, GraphRail>>(StateSubscriptionField.RAILS).toDomainRails()
                    live.snapshot.shouldBeFalse()
                    live.entries shouldBe listOf(StateEntry(pos, 1, occupied), StateEntry(other, 1, second))
                    applied.apply(live)
                }
                streams.railStateStream.publish(mapOf(pos to turning, other to second))
                streams.railStateStream.publish(mapOf(other to second))
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAILS, applied.subscription())
                    val replay = graphNext<StateBatch<PosInt, GraphRail>>(StateSubscriptionField.RAILS).toDomainRails()
                    replay.snapshot.shouldBeFalse()
                    replay.entries shouldBe listOf(StateEntry(pos, 2, turning), StateEntry(pos, 3, null))
                    applied.apply(replay)
                    applied.valuesByKey() shouldBe mapOf(other to second)
                    streams.railStateStream.publish(mapOf(pos to occupied, other to second))
                    graphNext<StateBatch<PosInt, GraphRail>>(StateSubscriptionField.RAILS).toDomainRails().entries shouldBe
                        listOf(StateEntry(pos, 4, occupied))
                }
                client.webSocket(url) {
                    while (legacyUpdates.railConnections.isEmpty()) delay(1)
                    legacyUpdates.rails(listOf(rail))
                    receiveDeserialized<List<LargeRailData>>() shouldBe listOf(rail)
                }
                repeat(4097) { index ->
                    streams.railStateStream.publish(mapOf(pos to rail.copy(turning = index % 2 == 0), other to second))
                }
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAILS, applied.subscription())
                    val snapshot = graphNext<StateBatch<PosInt, GraphRail>>(StateSubscriptionField.RAILS).toDomainRails()
                    snapshot.snapshot.shouldBeTrue()
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe mapOf(pos to turning, other to second)
                }
            }
        }

        test("rail groups snapshot replay and legacy payload") {
            val group = RailGroup()
            val uuid = group.uuid
            val initial = RailGroupState(uuid, false, false, false, null)
            val locked = initial.copy(locked = true)
            val reserved = initial.copy(reserved = true)
            railGroups.definitions.add(group)
            streams.railGroupStateStream.reset(mapOf(uuid to initial))
            withServer { client, base ->
                val url = "$base/api/railgroups/state/ws"
                val applied = AppliedStates<Uuid, RailGroupState>(setOf(uuid))
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAIL_GROUPS, applied.subscription())
                    val snapshot = graphNext<StateBatch<Uuid, RailGroupState>>(StateSubscriptionField.RAIL_GROUPS)
                    snapshot.snapshot.shouldBeTrue()
                    snapshot.entries shouldBe listOf(StateEntry(uuid, 0, initial))
                    applied.apply(snapshot)
                }
                streams.railGroupStateStream.publish(mapOf(uuid to locked))
                streams.railGroupStateStream.publish(mapOf(uuid to reserved))
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAIL_GROUPS, applied.subscription())
                    val replay = graphNext<StateBatch<Uuid, RailGroupState>>(StateSubscriptionField.RAIL_GROUPS)
                    replay.snapshot.shouldBeFalse()
                    replay.entries shouldBe listOf(StateEntry(uuid, 1, locked), StateEntry(uuid, 2, reserved))
                    applied.apply(replay)
                    streams.railGroupStateStream.publish(emptyMap())
                    applied.apply(graphNext(StateSubscriptionField.RAIL_GROUPS))
                    applied.valuesByKey().shouldBeEmpty()
                }
                client.webSocket(url) {
                    sendSerialized(setOf(uuid))
                    while (legacyUpdates.railGroupConnections.isEmpty()) delay(1)
                    legacyUpdates.railGroups(emptyMap())
                    receiveDeserialized<RailGroupState>() shouldBe initial
                }
                repeat(4097) { index ->
                    streams.railGroupStateStream.publish(mapOf(uuid to initial.copy(locked = index % 2 == 0)))
                }
                client.graphSocket(base) {
                    graphSubscribe(StateSubscriptionField.RAIL_GROUPS, applied.subscription())
                    val snapshot = graphNext<StateBatch<Uuid, RailGroupState>>(StateSubscriptionField.RAIL_GROUPS)
                    snapshot.snapshot.shouldBeTrue()
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe mapOf(uuid to locked)
                }
            }
        }

        test("authenticated picker resumes without issuing another tool and preserves both legacy routes") {
            checkPicker()
        }
    }

    private suspend fun checkPicker() = withServer { client, base ->
        val tool = PositionTool.BLOCK
        client.get("${base.replaceFirst("ws:", "http:")}/test-session")
        val id = Uuid.random()
        val applied = AppliedStates<PosInt, Long>(null)
        client.graphSocket(base) {
            graphOperation("start", startPositionSelection(id.toString(), tool.name))
            decodeGraphResult<Boolean>(graphRead(), "startPositionSelection").shouldBeTrue()
            graphRead().type shouldBe "complete"
            graphSubscribe(StateSubscriptionField.POSITIONS, applied.subscription(), id.toString(), tool.name)
            graphNext<StateBatch<PosInt, Long>>(StateSubscriptionField.POSITIONS).snapshot.shouldBeTrue()
            // Simulate disconnect before committing the initial cursor.
        }
        client.graphSocket(base) {
            graphOperation("start", startPositionSelection(id.toString(), tool.name))
            decodeGraphResult<Boolean>(graphRead(), "startPositionSelection").shouldBeTrue()
            graphRead().type shouldBe "complete"
            graphSubscribe(StateSubscriptionField.POSITIONS, applied.subscription(), id.toString(), tool.name)
            val snapshot = graphNext<StateBatch<PosInt, Long>>(StateSubscriptionField.POSITIONS)
            snapshot.snapshot.shouldBeTrue()
            snapshot.entries.shouldBeEmpty()
            applied.apply(snapshot)
            positionSelections.publish(player, tool, pos)
            applied.apply(graphNext(StateSubscriptionField.POSITIONS))
            applied.valuesByKey() shouldBe mapOf(pos to 1L)
        }
        positionSelections.publish(player, tool, pos)
        positionSelections.publish(player, tool, other)
        client.graphSocket(base) {
            graphSubscribe(StateSubscriptionField.POSITIONS, applied.subscription(), id.toString(), tool.name)
            val replay = graphNext<StateBatch<PosInt, Long>>(StateSubscriptionField.POSITIONS)
            replay.snapshot.shouldBeFalse()
            replay.entries shouldBe listOf(StateEntry(pos, 2, 2L), StateEntry(other, 1, 1L))
            applied.apply(replay)
            positionSelections.publish(player, tool, other)
            graphNext<StateBatch<PosInt, Long>>(StateSubscriptionField.POSITIONS).entries shouldBe
                listOf(StateEntry(other, 2, 2L))
        }
        positionSelections.reset()
        client.graphSocket(base) {
            graphSubscribe(StateSubscriptionField.POSITIONS, applied.subscription(), id.toString(), tool.name)
            val snapshot = graphNext<StateBatch<PosInt, Long>>(StateSubscriptionField.POSITIONS)
            snapshot.snapshot.shouldBeTrue()
            snapshot.epoch shouldNotBe applied.epoch
            snapshot.entries.shouldBeEmpty()
        }
        preparations.toList() shouldBe listOf(tool to true)
        for ((legacyTool, path) in listOf(PositionTool.BLOCK to "block", PositionTool.SIGNAL to "signal")) {
            client.webSocket("$base/api/railgroups/ws/$path") {
                while (legacyPositions.connection(player, legacyTool) == null) delay(1)
                legacyUpdates.position(player, legacyTool, pos) {} shouldBe true
                receiveDeserialized<PosInt>() shouldBe pos
            }
        }
        preparations.toList() shouldBe listOf(tool to true, PositionTool.BLOCK to false, PositionTool.SIGNAL to false)
    }

    private suspend fun withServer(block: suspend (HttpClient, String) -> Unit) {
        preparations.clear()
        val components = testServerApplication(streams, railGroups, signals = signals) { uuid, tool, reuse ->
            uuid shouldBe player
            preparations.add(tool to reuse)
        }
        positionSelections = components.koin.get()
        legacyUpdates = components.koin.get()
        legacyPositions = components.koin.get()
        val routes = serverRoutes(components)
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installWebCTCServerPlugins()
            routing {
                get("/test-session") {
                    call.sessions.set(UserSession("test", player))
                    call.respondText("OK")
                }
                for (path in listOf("/graphql", "/api/rails", "/api/signals", "/api/formations", "/api/railgroups")) {
                    route(path, routes.getValue(path).install(this))
                }
            }
        }.start()
        val client = HttpClient(CIO) {
            install(HttpCookies)
            install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(kotlinxJson) }
        }
        try {
            val port = server.engine.resolvedConnectors().single().port
            withTimeout(15_000) { block(client, "ws://127.0.0.1:$port") }
        } finally {
            client.close()
            server.stop(0, 1000)
            railGroups.definitions.restore(emptyList(), emptyList())
            signals.replace(emptyMap())
            positionSelections.reset()
            components.close()
        }
    }
}
