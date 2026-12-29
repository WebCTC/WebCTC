package org.webctc.stream

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.sessions.sessions
import io.ktor.server.sessions.set
import org.webctc.adapter.http.auth.UserSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.webctc.adapter.http.installWebCTCServerPlugins
import org.webctc.application.service.WorldStateStreams
import org.webctc.adapter.minecraft.storage.TeConData
import org.webctc.common.types.PosDouble
import org.webctc.common.types.PosInt
import org.webctc.common.types.PosInt2D
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.tecon.shape.TrainNumber
import org.webctc.domain.PositionSelections
import org.webctc.domain.PositionTool
import org.webctc.railgroup.RailGroupData
import kotlin.uuid.Uuid
import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.rail.NeighborPos
import org.webctc.common.types.rail.RailMapData
import org.webctc.common.types.rail.RailMapSwitchData
import org.webctc.common.types.rail.WebCTCRailPosition
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.common.types.tecon.TeConLeverRuntimeState
import org.webctc.common.types.tecon.TeConLeverSide
import org.webctc.common.types.tecon.shape.DirectLeverSide
import org.webctc.common.types.tecon.shape.TeConLever
import org.webctc.common.types.tecon.shape.Signal
import org.webctc.common.types.trains.ControlCarState
import org.webctc.common.types.trains.FormationState
import org.webctc.bootstrap.serverRoutes
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class ApolloBrowserTest : FunSpec({
    val chrome = System.getenv("CHROME_BIN")?.let(::File)

    test("production map resumes Apollo subscriptions and shares signal updates with TeCon")
        .config(enabled = chrome?.isFile == true) {
        val streams = WorldStateStreams()
        val executable = requireNotNull(chrome)
        val bundle = File("../front/build/dist/js/productionExecutable/front.js")
        check(bundle.isFile) { "Production frontend bundle is missing" }
        val id = 9_007_199_254_740_993L
        val car = ControlCarState(PosDouble(0.0, 64.0, 0.0), "Apollo initial", "", false)
        val initial = FormationState(id, 2, car, "", 0f)
        streams.formationStateStream.reset(mapOf(initial.id to initial))
        val railPos = PosInt(12, 64, 0)
        val nextPos = PosInt(13, 64, 0)
        val start = WebCTCRailPosition(railPos.x, railPos.y, railPos.z, 0, 0, 0, 12.25, 64.0, 0.0)
        val end = start.copy(blockX = nextPos.x, posX = 13.25)
        val rail = LargeRailData(railPos, railMaps = listOf(RailMapData(start, end, 1.0, NeighborPos(railPos, nextPos))))
        val distantPos = PosInt(-300, 64, 0)
        val distantEnd = PosInt(-299, 64, 0)
        val distantStartRP = start.copy(blockX = distantPos.x, posX = -299.75)
        val distantEndRP = end.copy(blockX = distantEnd.x, posX = -298.75)
        val distantRail = LargeRailData(distantPos, railMaps = listOf(
            RailMapData(distantStartRP, distantEndRP, 1.0, NeighborPos(distantPos, distantEnd))
        ))
        streams.railStateStream.reset(mapOf(railPos to rail, distantPos to distantRail))
        val signal = SignalData(PosInt(-12, 64, 3), 30f, 0, 1, "signal")
        streams.signalStateStream.reset(mapOf(signal.pos to signal))
        val lever = TeConLever(id = "fixture", left = DirectLeverSide())
        val railGroups = RailGroupData("test-rail-groups")
        val teCons = TeConData("test-tecons")
        val group = RailGroup(name = "Apollo picker fixture")
        railGroups.definitions.add(group)
        val movingFolder = railGroups.definitions.add(RailGroupFolder(name = "Move source folder"))
        val destination = railGroups.definitions.add(RailGroupFolder(name = "Move destination"))
        val staleGroup = railGroups.definitions.add(RailGroup(name = "Move stale group"))
        val initialGroup = RailGroupState(group.uuid, false, false, true, "Panel initial")
        streams.railGroupStateStream.reset(mapOf(group.uuid to initialGroup))
        val trainNumber = TrainNumber(end = PosInt2D(80, 30), railGroupList = setOf(group.uuid))
        val tecon = TeCon(parts = listOf(Signal(signalPos = signal.pos), lever, trainNumber))
        val active = TeConLeverRuntimeState(leverId = lever.id, activeSide = TeConLeverSide.L, cancelable = true)
        val runtime = TeConRuntimeState(listOf(active))
        streams.teConRuntimeStream.reset(mapOf(tecon.uuid to runtime))
        teCons.definitions.add(tecon)
        val player = Uuid.random()
        val prepared = java.util.concurrent.ConcurrentLinkedQueue<PositionTool>()
        val components = testServerApplication(streams, railGroups, teCons) { uuid, tool, _ ->
            uuid shouldBe player
            prepared.add(tool)
        }
        val positions = components.koin.get<PositionSelections>()
        val routes = serverRoutes(components)
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installWebCTCServerPlugins()
            routing {
                route("/graphql", routes.getValue("/graphql").install(this))
                get("/") {
                    call.sessions.set(UserSession("browser-fixture", player))
                    call.respondText("<!doctype html><html><body><script>$captureApollo</script>" +
                        "<script src='/front.js'></script></body></html>",
                        ContentType.Text.Html)
                }
                get("/front.js") { call.respondFile(bundle) }
            }
        }.start()
        val client = HttpClient(CIO) { install(WebSockets) }
        val profile = Files.createTempDirectory("webctc-chrome").toFile()
        val chromeLog = File(profile, "chrome.log")
        val process = ProcessBuilder(
            executable.absolutePath, "--headless", "--disable-gpu", "--no-first-run",
            "--remote-debugging-port=0", "--user-data-dir=${profile.absolutePath}", "about:blank",
        ).redirectErrorStream(true).redirectOutput(chromeLog).start()
        try {
            withTimeout(60_000) {
                val portFile = File(profile, "DevToolsActivePort")
                while (!portFile.isFile || portFile.length() == 0L) {
                    check(process.isAlive) { chromeLog.readText() }
                    delay(25)
                }
                val debuggerPort = portFile.readLines().first()
                val targets = kotlinxJson.parseToJsonElement(client.get("http://127.0.0.1:$debuggerPort/json/list").bodyAsText())
                val page = targets.jsonArray.first { it.jsonObject["type"]?.jsonPrimitive?.content == "page" }.jsonObject
                client.webSocket(page.getValue("webSocketDebuggerUrl").jsonPrimitive.content) {
                    val devTools = DevTools(this)
                    val port = server.engine.resolvedConnectors().single().port
                    devTools.call("Page.navigate", "url" to "http://127.0.0.1:$port/")
                    devTools.waitFor("document.body?.innerText.includes('Apollo initial')")
                    val railElement = """document.querySelector('path[d^="M12.25 "]')"""
                    val distantElement = """document.querySelector('path[d^="M-299.75 "]')"""
                    devTools.waitFor("$railElement?.getAttribute('stroke') === 'white' && $distantElement !== null")
                    devTools.evaluate("window.unchangedRailPath = $distantElement")
                    streams.railStateStream.publish(mapOf(railPos to rail.copy(isTrainOnRail = true), distantPos to distantRail))
                    devTools.waitFor("$railElement?.getAttribute('stroke') === 'red'")
                    devTools.assertApollo("$distantElement === window.unchangedRailPath")

                    val signalMarker = "document.getElementById('signal,${signal.pos}')"
                    devTools.waitFor("$signalMarker?.getAttribute('fill') === 'darkslategray'")
                    devTools.assertApollo("window.apolloFixture.signalFields.includes('blockDirection,rotation,signalLevel')")
                    streams.signalStateStream.publish(emptyMap())
                    devTools.waitFor("$signalMarker === null")

                    // Cross the production Ktor ping interval and its pong timeout with no state updates.
                    delay(21_000)
                    devTools.assertApollo("window.apolloFixture.isInitialSubscriptionOpen()")
                    val live = initial.copy(controlCar = car.copy(name = "Apollo live"))
                    streams.formationStateStream.publish(mapOf(live.id to live))
                    devTools.waitFor("document.body?.innerText.includes('Apollo live')")
                    devTools.assertApollo("window.apolloFixture.isInitialSubscriptionOpen()")

                    devTools.evaluate("window.apolloFixture.socket.close(4000, 'test disconnect')")
                    val resumed = live.copy(controlCar = car.copy(name = "Apollo resumed"))
                    streams.formationStateStream.publish(mapOf(resumed.id to resumed))
                    val switch = RailMapSwitchData(start, end, 1.0, NeighborPos(railPos, nextPos), true)
                    streams.railStateStream.publish(mapOf(railPos to rail.copy(isTrainOnRail = true, railMaps = listOf(switch))))
                    streams.signalStateStream.publish(mapOf(signal.pos to signal))
                    devTools.waitFor("document.body?.innerText.includes('Apollo resumed')")
                    devTools.waitFor("$railElement?.getAttribute('stroke') === 'gray' && $distantElement === null")
                    devTools.waitFor("$signalMarker?.getAttribute('fill') === 'darkslategray'")
                    streams.signalStateStream.publish(emptyMap())
                    devTools.assertApollo("window.apolloFixture.trace.some(event => " +
                        "event.type === 'close' && event.code === 4000 && event.reason === 'test disconnect')")
                    val requests = devTools.evaluate("JSON.stringify(window.apolloFixture.requests)")
                    val resumedFromCursor = devTools.evaluate(
                        "window.apolloFixture.requests.some(text => text.includes('$id') && " +
                            "JSON.parse(text).payload.variables.request.cursors?.some(cursor => cursor.seq === 1) && " +
                            "JSON.parse(text).payload.variables.request.epoch != null)",
                    )?.jsonPrimitive?.boolean
                    withClue(requests.toString()) { resumedFromCursor shouldBe true }

                    // Withhold the tail of a replacement snapshot and disconnect after its first frame is visible.
                    val filler = (1000..1254).associate { x ->
                        val key = PosInt(x, 64, 0)
                        key to LargeRailData(key, railMaps = emptyList())
                    }
                    devTools.evaluate("window.apolloFixture.holdRailTail = true")
                    streams.railStateStream.reset(mapOf(railPos to rail) + filler + (distantPos to distantRail))
                    devTools.waitFor("window.apolloFixture.heldRailTail && $railElement?.getAttribute('stroke') === 'white' && $distantElement === null")
                    devTools.evaluate("window.apolloFixture.holdRailTail = false; window.apolloFixture.socket.close(4000, 'interrupt snapshot')")
                    streams.railStateStream.reset(mapOf(distantPos to distantRail))
                    devTools.waitFor("$railElement === null && $distantElement !== null")
                    devTools.assertApollo("window.apolloFixture.railRequests.at(-1).epoch == null && " +
                        "window.apolloFixture.railRequests.at(-1).cursors.length === 0")

                    devTools.evaluate("history.pushState(null, '', '/login'); window.dispatchEvent(new PopStateEvent('popstate'))")
                    devTools.waitFor("window.apolloFixture.completed")
                    println(devTools.evaluate("JSON.stringify(window.apolloFixture.trace)")?.jsonPrimitive?.content)

                    devTools.evaluate("history.pushState(null, '', '/p/tecons/view/${tecon.uuid}'); " +
                        "window.dispatchEvent(new PopStateEvent('popstate'))")
                    val leverSide = "document.querySelector('g[transform] > rect[x=\"-42\"]')"
                    devTools.waitFor("$leverSide?.getAttribute('fill') === 'gold'")
                    devTools.waitFor("document.body.innerText.includes('Panel initial')")
                    streams.railGroupStateStream.publish(mapOf(group.uuid to initialGroup.copy(trainName = "Panel live")))
                    devTools.waitFor("document.body.innerText.includes('Panel live')")
                    streams.teConRuntimeStream.publish(mapOf(tecon.uuid to TeConRuntimeState(listOf(active.copy(cancelable = false)))))
                    devTools.waitFor("$leverSide?.getAttribute('fill') === 'orange'")
                    devTools.evaluate("window.apolloFixture.runtimeSocket.close(4000, 'runtime disconnect')")
                    streams.teConRuntimeStream.publish(emptyMap())
                    streams.railGroupStateStream.publish(mapOf(group.uuid to initialGroup.copy(trainName = "Panel resumed")))
                    devTools.waitFor("document.body.innerText.includes('Panel resumed')")
                    devTools.waitFor("$leverSide?.getAttribute('fill') === '#d0d0d0'")
                    devTools.assertApollo("window.apolloFixture.runtimeRequests.some(it => it.epoch && it.seq === 1)")
                    val teconSignal = "document.querySelector('g[transform] > circle[r=\"12\"]')"
                    devTools.waitFor("$teconSignal && getComputedStyle($teconSignal).fill === 'rgb(32, 32, 32)'")
                    streams.signalStateStream.publish(mapOf(signal.pos to signal.copy(signalLevel = 2)))
                    devTools.waitFor("$teconSignal && getComputedStyle($teconSignal).fill === 'rgb(124, 252, 0)'")
                    devTools.assertApollo("window.apolloFixture.signalFields.includes('signalLevel')")
                    streams.signalStateStream.publish(emptyMap())
                    devTools.waitFor("$teconSignal && getComputedStyle($teconSignal).fill === 'rgb(32, 32, 32)'")

                    devTools.evaluate("history.pushState(null, '', '/p/railgroup'); window.dispatchEvent(new PopStateEvent('popstate'))")
                    val groupButton = "[...document.querySelectorAll('.MuiListItemButton-root')].find(el => el.innerText.includes('Apollo picker fixture'))"
                    devTools.waitFor("!!($groupButton)")
                    devTools.evaluate("($groupButton).click()")
                    val receiveButtons = "[...document.querySelectorAll('button')].filter(el => el.textContent.trim() === 'Receive')"
                    devTools.waitFor("$receiveButtons.length >= 2")
                    for ((index, tool) in listOf(PositionTool.BLOCK, PositionTool.SIGNAL).withIndex()) {
                        val requestsForTool = "window.apolloFixture.pickerRequests.filter(it => it.tool === '${tool.name}')"
                        val picker = "window.apolloFixture.pickerSocket"
                        devTools.evaluate("$receiveButtons[$index].click()")
                        devTools.waitFor("$requestsForTool.some(it => it.initial)")
                        val first = PosInt(123 + index, 64, 4)
                        val second = PosInt(133 + index, 64, 6)
                        positions.publish(player, tool, first) shouldBe true
                        devTools.waitFor("[...document.querySelectorAll('[role=dialog] input')].some(el => el.value === '${first.x}')")
                        devTools.evaluate("$picker.close(4000, 'picker disconnect')")
                        positions.publish(player, tool, second)
                        devTools.waitFor("[...document.querySelectorAll('[role=dialog] input')].some(el => el.value === '${second.x}')")
                        devTools.assertApollo("$requestsForTool.some(it => it.epoch && it.cursors.some(cursor => cursor.seq === 1))")
                        devTools.evaluate("[...document.querySelectorAll('[role=dialog] button')].find(el => el.textContent.trim() === 'Close').click()")
                        devTools.waitFor("document.querySelector('[role=dialog]') === null")
                    }
                    prepared.toList() shouldBe listOf(PositionTool.BLOCK, PositionTool.SIGNAL)

                    fun treeButton(label: String) =
                        "[...document.querySelectorAll('.MuiListItemButton-root')].find(el => el.textContent.includes('$label'))"
                    val source = treeButton(movingFolder.name)
                    val target = treeButton(destination.name)
                    val stale = treeButton(staleGroup.name)
                    devTools.waitFor("!!($source) && !!($target) && !!($stale)")
                    railGroups.definitions.removeGroup(staleGroup.uuid) shouldBe true
                    for (button in listOf(groupButton, source, stale)) {
                        devTools.evaluate("($button).dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true }))")
                    }
                    devTools.evaluate("""
                        (() => {
                            const dataTransfer = new DataTransfer();
                            ($source).closest('[draggable=true]').dispatchEvent(
                                new DragEvent('dragstart', { bubbles: true, dataTransfer }));
                            ($target).dispatchEvent(new DragEvent('drop', { bubbles: true, cancelable: true, dataTransfer }));
                        })()
                    """.trimIndent())
                    devTools.waitFor("document.querySelector('[role=alert]')?.textContent.includes('current saved locations')")
                    devTools.waitFor("!($stale) && !document.body.innerText.includes('${movingFolder.name}')")
                    railGroups.definitions.folder(movingFolder.uuid)?.parentUuid shouldBe destination.uuid
                    devTools.evaluate("($target).click()")
                    devTools.waitFor("document.body.innerText.includes('${movingFolder.name}')")
                }
            }
        } finally {
            client.close()
            process.destroy()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            }
            server.stop(0, 1000)
            components.close()
            teCons.definitions.remove(tecon.uuid)
            railGroups.definitions.removeGroup(group.uuid)
            profile.deleteRecursively()
        }
    }
})

private class DevTools(private val socket: DefaultClientWebSocketSession) {
    private var nextId = 0

    suspend fun call(method: String, vararg args: Pair<String, String>): JsonObject {
        val id = ++nextId
        val message = buildJsonObject {
            put("id", id)
            put("method", method)
            put("params", buildJsonObject { args.forEach { (key, value) -> put(key, value) } })
        }
        socket.send(Frame.Text(message.toString()))
        while (true) {
            val reply = kotlinxJson.parseToJsonElement((socket.incoming.receive() as Frame.Text).readText()).jsonObject
            if (reply["id"]?.jsonPrimitive?.int == id) {
                check("error" !in reply) { reply.toString() }
                return reply.getValue("result").jsonObject
            }
        }
    }

    suspend fun evaluate(expression: String): JsonElement? {
        val reply = call("Runtime.evaluate", "expression" to expression)
        check("exceptionDetails" !in reply) { "$expression: $reply" }
        return reply["result"]?.jsonObject?.get("value")
    }

    suspend fun waitFor(expression: String) {
        val matched = withTimeoutOrNull(10_000) {
            while (evaluate(expression)?.jsonPrimitive?.booleanOrNull != true) delay(25)
            true
        }
        check(matched == true) {
            "Timed out waiting for $expression: " + evaluate("document.body?.innerText.slice(0, 400)")
        }
    }

    suspend fun assertApollo(expression: String) {
        val actual = evaluate(expression)?.jsonPrimitive?.booleanOrNull
        withClue(evaluate("JSON.stringify(window.apolloFixture.trace)")?.jsonPrimitive?.content.orEmpty()) {
            actual shouldBe true
        }
    }
}

private val captureApollo = """
    (() => {
        const fixture = window.apolloFixture = { requests: [], railRequests: [], runtimeRequests: [], pickerRequests: [], signalFields: [], trace: [], socket: null, id: null, completed: false };
        const sockets = new WeakMap();
        let nextSocket = 0;
        window.WebSocket = new Proxy(WebSocket, {
            construct(target, args, newTarget) {
                const socket = Reflect.construct(target, args, newTarget);
                if (new URL(socket.url).pathname === '/graphql') {
                    const index = nextSocket++;
                    sockets.set(socket, index);
                    socket.addEventListener('open', () => fixture.trace.push({ socket: index, type: 'open', url: socket.url }));
                    socket.addEventListener('message', event => {
                        const message = JSON.parse(event.data);
                        const railFrame = message.payload?.data?.railFrames;
                        if (fixture.holdRailTail && railFrame?.snapshotOffset > 0) {
                            fixture.heldRailTail = true;
                            event.stopImmediatePropagation();
                            return;
                        }
                        if (message.payload?.data?.positions?.snapshot) {
                            const request = fixture.pickerRequests.find(it => it.id === message.id);
                            if (request) request.initial = true;
                        }
                        for (const entry of message.payload?.data?.signals?.entries ?? []) {
                            if (entry.value) fixture.signalFields.push(Object.keys(entry.value).sort().join(','));
                        }
                        fixture.trace.push({ socket: index, direction: 'in', type: message.type, id: message.id });
                    });
                    socket.addEventListener('close', event => {
                        fixture.trace.push({ socket: index, type: 'close', code: event.code, reason: event.reason });
                    });
                }
                return socket;
            }
        });
        const send = WebSocket.prototype.send;
        WebSocket.prototype.send = function(data) {
            if (sockets.has(this)) {
                const text = typeof data === 'string' ? data : new TextDecoder().decode(data);
                const message = JSON.parse(text);
                fixture.trace.push({ socket: sockets.get(this), direction: 'out', type: message.type, id: message.id,
                    operation: message.payload?.operationName });
                if (message.type === 'subscribe' && message.payload.operationName === 'WatchFormationStates') {
                    window.apolloFixture.requests.push(text);
                    window.apolloFixture.socket = this;
                    window.apolloFixture.id = message.id;
                }
                if (message.type === 'subscribe' && message.payload.operationName === 'WatchRailFrames') {
                    fixture.railRequests.push(message.payload.variables.request);
                }
                if (message.type === 'subscribe' && message.payload.operationName === 'WatchTeConRuntime') {
                    fixture.runtimeRequests.push(message.payload.variables);
                    fixture.runtimeSocket = this;
                }
                if (message.type === 'subscribe' && message.payload.operationName === 'WatchPositionSelection') {
                    const vars = message.payload.variables;
                    fixture.pickerRequests.push({ id: message.id, tool: vars.tool, ...vars.request });
                    fixture.pickerSocket = this;
                }
                if (message.type === 'complete' && message.id === window.apolloFixture.id) {
                    window.apolloFixture.completed = true;
                }
            }
            return send.call(this, data);
        };
        fixture.isInitialSubscriptionOpen = function() {
            const trace = fixture.trace;
            const init = trace.findIndex(event => event.socket === 0 && event.type === 'connection_init');
            const ack = trace.findIndex(event => event.socket === 0 && event.type === 'connection_ack');
            const subscribe = trace.findIndex(event => event.socket === 0 && event.type === 'subscribe' &&
                event.operation === 'WatchFormationStates');
            const next = trace.findIndex(event => event.socket === 0 && event.type === 'next' &&
                event.id === trace[subscribe]?.id);
            return fixture.socket?.readyState === WebSocket.OPEN &&
                trace.filter(event => event.type === 'open').length === 1 &&
                init >= 0 && init < ack && ack < subscribe && subscribe < next &&
                !trace.some(event => event.type === 'close' || event.type === 'error' || event.type === 'complete');
        };
    })();
""".trimIndent()
