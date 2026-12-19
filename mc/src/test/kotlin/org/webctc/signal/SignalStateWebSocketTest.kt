package org.webctc.signal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.serialization.kotlinx.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import io.ktor.websocket.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.webctc.adapter.http.auth.UserSession
import org.webctc.adapter.minecraft.storage.SignalCacheData
import org.webctc.common.types.*
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.signal.SignalState
import org.webctc.bootstrap.serverRoutes
import org.webctc.application.service.WorldStateStreams
import org.webctc.adapter.legacy.LegacyWorldUpdates
import org.webctc.stream.*
import io.ktor.server.websocket.WebSockets as ServerWebSockets

class SignalStateWebSocketTest : FunSpec() {
    private val streams = WorldStateStreams()
    private val signalCache = SignalCacheData("test-signals")
    private lateinit var updates: LegacyWorldUpdates
    private val pos = PosInt(12, 64, -3)
    private val other = PosInt(13, 64, -3)
    private val positions = setOf(pos, other)

    init {
        test("snapshot before updates and resume into live") {
            withServer { client, url ->
                val applied = AppliedStates<PosInt, SignalData>(positions)
                client.graphSocket(url) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    val initial = incoming.receive() as Frame.Text
                    // The server has fixed the snapshot. Publish changes before the viewer decodes or applies it.
                    streams.signalStateStream.publish(signals(1, 10))
                    streams.signalStateStream.publish(signals(2, 11))
                    val snapshot = decodeGraphFrame<StateBatch<PosInt, SignalData>>(initial.readText(), StateSubscriptionField.SIGNALS)
                    snapshot.snapshot shouldBe true
                    snapshot.entries.map { it.seq } shouldBe listOf(0L, 0L)
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe signals(0, 10)
                    receiveThrough(applied, listOf(
                        StateEntry(pos, 1, signal(1, pos)),
                        StateEntry(pos, 2, signal(2, pos)),
                        StateEntry(other, 1, signal(11, other)),
                    ))
                }
                applied.subscription().cursors.associate { it.key to it.seq } shouldBe mapOf(pos to 2L, other to 1L)
                streams.signalStateStream.publish(signals(3, 11))
                streams.signalStateStream.publish(signals(4, 11))
                client.graphSocket(url) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    receiveThrough(applied, listOf(StateEntry(pos, 3, signal(3, pos)), StateEntry(pos, 4, signal(4, pos))))
                    streams.signalStateStream.publish(signals(5, 11))
                    receiveThrough(applied, listOf(StateEntry(pos, 5, signal(5, pos))))
                }
            }
        }

        test("expired cursor and new epoch get snapshots") {
            withServer { client, url ->
                val applied = AppliedStates<PosInt, SignalData>(positions)
                client.graphSocket(url) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    applied.apply(graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS))
                }
                for (level in 1..4097) streams.signalStateStream.publish(signals(level, 10))
                client.graphSocket(url) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    val snapshot = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    snapshot.snapshot shouldBe true
                    snapshot.entries.first { it.key == pos } shouldBe StateEntry(pos, 4097, signal(4097, pos))
                    applied.apply(snapshot)
                    streams.signalStateStream.publish(signals(0, 10))
                    receiveThrough(applied, listOf(StateEntry(pos, 4098, signal(0, pos))))
                }
                val oldEpoch = applied.subscription().epoch
                streams.signalStateStream.reset(signals(7, 20))
                client.graphSocket(url) {
                    graphSubscribe(StateSubscriptionField.SIGNALS, applied.subscription())
                    val snapshot = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
                    snapshot.snapshot shouldBe true
                    snapshot.epoch shouldNotBe oldEpoch
                    applied.apply(snapshot)
                    applied.valuesByKey() shouldBe signals(7, 20)
                }
            }
        }

        test("legacy route still receives bare signal state") {
            withServer { client, url ->
                client.webSocket(url) {
                    sendSerialized(setOf(pos))
                    val ticks = launch {
                        while (true) {
                            updates.signals()
                            delay(10)
                        }
                    }
                    try {
                        val frame = incoming.receive() as Frame.Text
                        val payload = kotlinxJson.parseToJsonElement(frame.readText())
                        payload shouldBe kotlinxJson.parseToJsonElement("""{"pos":{"x":12,"y":64,"z":-3},"level":0}""")
                        signalCache.replace(mapOf(pos to signal(6)))
                        receiveDeserialized<SignalState>() shouldBe SignalState(pos, 6)
                        signalCache.replace(emptyMap())
                        receiveDeserialized<SignalState>() shouldBe SignalState(pos, 0)
                    } finally {
                        ticks.cancel()
                    }
                }
            }
        }
    }

    private suspend fun DefaultClientWebSocketSession.receiveThrough(
        applied: AppliedStates<PosInt, SignalData>,
        expected: List<StateEntry<PosInt, SignalData>>,
    ) {
        val received = mutableListOf<StateEntry<PosInt, SignalData>>()
        while (received.size < expected.size) {
            val batch = graphNext<StateBatch<PosInt, SignalData>>(StateSubscriptionField.SIGNALS)
            batch.snapshot shouldBe false
            received.addAll(batch.entries)
            applied.apply(batch)
        }
        received shouldBe expected
        expected.associateBy { it.key }.forEach { (pos, entry) ->
            applied.valuesByKey()[pos] shouldBe entry.value
        }
    }

    private fun signal(level: Int, position: PosInt = pos) = SignalData(position, 0f, level, 0, "")

    private fun signals(level: Int, otherLevel: Int) = mapOf(pos to signal(level), other to signal(otherLevel, other))

    private suspend fun withServer(block: suspend (HttpClient, String) -> Unit) {
        streams.signalStateStream.reset(signals(0, 10))
        signalCache.replace(mapOf(pos to signal(0)))
        val components = testServerApplication(streams, signals = signalCache)
        updates = components.koin.get()
        val routes = serverRoutes(components)
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            install(ServerWebSockets) {
                contentConverter = KotlinxWebsocketSerializationConverter(kotlinxJson)
            }
            install(Sessions) { cookie<UserSession>("test") }
            routing {
                route("/graphql", routes.getValue("/graphql").install(this))
                route("/api/signals", routes.getValue("/api/signals").install(this))
            }
        }.start()
        val client = HttpClient(CIO) {
            install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(kotlinxJson) }
        }
        try {
            val port = server.engine.resolvedConnectors().single().port
            withTimeout(15_000) { block(client, "ws://127.0.0.1:$port/api/signals/state/ws") }
        } finally {
            client.close()
            server.stop(0, 1000)
            components.close()
            signalCache.replace(emptyMap())
        }
    }
}
