package org.webctc.stream

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import io.ktor.server.sessions.sessions
import io.ktor.server.sessions.set
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.webctc.adapter.http.auth.UserSession
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.operation.JavaScriptOperation
import org.webctc.common.types.tecon.operation.RedStoneOperation
import org.webctc.common.types.tecon.operation.ReserveOperation
import org.webctc.common.types.tecon.shape.TeConLever
import org.webctc.common.types.tecon.shape.SelectLeverSide
import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.waypoint.WayPoint
import org.webctc.adapter.minecraft.storage.*
import org.webctc.application.service.EditorDefinitions
import org.webctc.railgroup.RailGroupData
import org.webctc.application.service.WayPointService
import org.webctc.adapter.http.installWebCTCServerPlugins
import org.webctc.bootstrap.serverRoutes
import org.webctc.adapter.minecraft.ServerTickDispatcher
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import kotlin.uuid.Uuid

class DomainOperationsTest : FunSpec({
    test("waypoint service saves snapshots and schedules world data writes") {
        val data = WayPointCacheData("repository-test")
        val groups = RailGroupData("groups")
        val teCons = TeConData("tecon")
        val savedData = WebCTCSavedData(
            RailCacheData("rails"), SignalCacheData("signals"), data, CredentialData("credentials"), groups, teCons,
        )
        val saves = MinecraftDefinitionSaveRequests(savedData)
        val service = WayPointService(EditorDefinitions(groups.definitions, data.definitions, teCons.definitions), saves)
        val saved = WayPoint("repository-test", "fixture")
        try {
            service.save(saved.identifyName, saved)
            val snapshot = service.waypoints().single { it.identifyName == saved.identifyName }
            snapshot.displayName = "outside the repository"
            service.waypoints().single { it.identifyName == saved.identifyName }.displayName shouldBe "fixture"
            data.isDirty shouldBe true
            data.setDirty(false)
            service.delete(saved.identifyName)
            service.waypoints().none { it.identifyName == saved.identifyName } shouldBe true
            data.isDirty shouldBe true
        } finally {
            data.definitions.remove(saved.identifyName)
        }
    }

    test("GraphQL editors and legacy routes share state and enforce authentication") {
        val teCons = TeConData("test-tecons")
        val waypointData = WayPointCacheData("test-waypoints")
        val components = testServerApplication(teCons = teCons, waypoints = waypointData)
        val routes = serverRoutes(components)
        val waypoint = WayPoint("domain-operation-test", "from GraphQL")
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installWebCTCServerPlugins()
            routing {
                get("/test-session") {
                    call.sessions.set(UserSession("editor", Uuid.random()))
                    call.respondText("OK")
                }
                for (path in listOf("/graphql", "/api/waypoints", "/api/tecons", "/api/railgroups")) route(path, routes.getValue(path).install(this))
            }
        }.start()
        val client = HttpClient(CIO) {
            install(HttpCookies)
            install(WebSockets)
        }
        try {
            withTimeout(15_000) {
                val base = "http://127.0.0.1:${server.engine.resolvedConnectors().single().port}"
                val save = GraphOperation(
                    "mutation(\$id: ID!, \$input: WaypointInput!) { saveWaypoint(id: \$id, input: \$input) { displayName } }",
                    buildJsonObject {
                        put("id", waypoint.identifyName)
                        putJsonObject("input") {
                            put("identifyName", waypoint.identifyName)
                            put("displayName", waypoint.displayName)
                            fun point() = buildJsonObject { put("x", 0); put("y", 0); put("z", 0) }
                            put("pos", point())
                            putJsonObject("range") {
                                put("kind", "CIRCLE")
                                put("center", point())
                                put("radius", 100)
                            }
                        }
                    },
                )
                suspend fun execute(operation: GraphOperation) = client.post("$base/graphql") {
                    contentType(ContentType.Application.Json)
                    setBody(kotlinxJson.encodeToString(operation))
                }.bodyAsText()

                execute(save) shouldContain "Authentication required"
                waypointData.definitions.idsStartingWith(waypoint.identifyName).contains(waypoint.identifyName) shouldBe false

                client.get("$base/test-session")
                client.post("$base/graphql") {
                    header(HttpHeaders.Origin, "https://foreign.invalid")
                    contentType(ContentType.Application.Json)
                    setBody(kotlinxJson.encodeToString(save))
                }.status shouldBe HttpStatusCode.Forbidden

                execute(save) shouldContain "from GraphQL"
                client.get("$base/api/waypoints").bodyAsText() shouldContain "from GraphQL"

                val patch = client.patch("$base/api/waypoints/${waypoint.identifyName}") {
                    contentType(ContentType.Application.Json)
                    setBody(kotlinxJson.encodeToString(waypoint.copy(displayName = "from legacy")))
                }
                patch.status shouldBe HttpStatusCode.OK
                execute(GraphOperation("{ waypoints { displayName range { kind radius } } }")) shouldContain "from legacy"

                val delete = GraphOperation(
                    "mutation(\$id: ID!) { deleteWaypoint(id: \$id) }",
                    buildJsonObject { put("id", waypoint.identifyName) },
                )
                execute(delete) shouldContain "\"deleteWaypoint\":true"
                waypointData.definitions.idsStartingWith(waypoint.identifyName).contains(waypoint.identifyName) shouldBe false

                val createFolder = execute(GraphOperation("mutation { createFolder { uuid } }"))
                val folderId = kotlinxJson.parseToJsonElement(createFolder).jsonObject.getValue("data").jsonObject
                    .getValue("createFolder").jsonObject.getValue("uuid").jsonPrimitive.content
                try {
                    execute(GraphOperation(
                        """mutation { saveFolder(id: "$folderId", input: {name: "shared folder", parentUuid: null}) { name } }""",
                    )) shouldContain "shared folder"
                    client.get("$base/api/railgroups/folders").bodyAsText() shouldContain "shared folder"
                    execute(GraphOperation("{ railGroupFolders { uuid name parentUuid } }")) shouldContain "shared folder"
                } finally {
                    execute(GraphOperation("""mutation { deleteFolder(id: "$folderId") }"""))
                }

                val railGroup = client.post("$base/api/railgroups").bodyAsText()
                val groupId = kotlinxJson.parseToJsonElement(railGroup).jsonObject.getValue("uuid").jsonPrimitive.content
                try {
                    val saveGroup = execute(GraphOperation(
                        """
                        mutation {
                          saveRailGroup(id: "$groupId", input: {
                            name: "shared group", railPosList: [{x: 2, y: 64, z: 5}],
                            rsPosList: [{x: 4, y: 65, z: 7, key: "main"}],
                            nextRailGroupList: [], displayPosList: [], folderUuid: null,
                            switchSettings: [{name: "point", switchRsPos: [{x: 1, y: 64, z: 3}],
                                              settingMap: [{key: "main", value: true}]}]
                          }) { name rsPosList { key } switchSettings { settingMap { value } } }
                        }
                        """.trimIndent(),
                    ))
                    saveGroup shouldContain "\"value\":true"
                    client.get("$base/api/railgroups/$groupId").bodyAsText() shouldContain "shared group"
                } finally {
                    client.delete("$base/api/railgroups/$groupId")
                }

                val teCon = kotlinxJson.decodeFromString<TeCon>(client.post("$base/api/tecons").bodyAsText())
                try {
                    execute(GraphOperation(
                        """
                        mutation {
                          saveTeCon(id: "${teCon.uuid}", input: { name: "typed panel", parts: [
                            {kind: SIGNAL, pos: {x: 1, y: 2}, zIndex: 3, signalPos: {x: 4, y: 5, z: 6}, rotation: null},
                            {kind: LEVER, pos: {x: 10, y: 20}, zIndex: 4, id: "lever", name: "lever", rotation: 90,
                             left: {kind: DIRECT, actions: [{name: "local", requireNoTrainToCancel: false, operations: []}]},
                             right: {kind: SELECT, actions: [{name: "set route", routeId: "R", requireNoTrainToCancel: true,
                              operations: [
                                {kind: RESERVE, chain: {railGroupIds: ["$groupId"], key: "chain"}, key: "reserve",
                                 reservedRedStonePosSet: [], lockedRedStonePosSet: []},
                                {kind: REDSTONE, redStonePosSet: [{x: 2, y: 3, z: 4}]},
                                {kind: JAVASCRIPT, script: "true"}
                              ]}]}},
                            {kind: ROUTE, pos: {x: 12, y: 23}, zIndex: 5, id: "R", name: "Route"}
                          ]})
                        }
                        """.trimIndent(),
                    )) shouldContain "\"saveTeCon\":true"
                    val payload = client.get("$base/api/tecons/${teCon.uuid}").bodyAsText()
                    val saved = kotlinxJson.decodeFromString<TeCon>(payload)
                    saved.parts.map { it.zIndex } shouldBe listOf(3, 4, 5)
                    val lever = saved.parts.filterIsInstance<TeConLever>().single()
                    val operations = (lever.right as SelectLeverSide).actions.single().operations.toList()
                    operations.map { it::class } shouldBe listOf(ReserveOperation::class, RedStoneOperation::class, JavaScriptOperation::class)
                    (operations[0] as ReserveOperation).chain.chain.map(Uuid::toString) shouldBe listOf(groupId)
                    execute(GraphOperation(
                        """{ teCon(id: "${teCon.uuid}") { parts { kind zIndex right { actions { routeId operations { kind } } } } } }""",
                    )) shouldContain "\"routeId\":\"R\""
                    execute(GraphOperation(
                        """mutation { operateTeCon(id: "${teCon.uuid}", request: {leverId: "lever", side: L, actionType: REQUEST}) {
                          ok leverStates { leverId activeSide cancelable }
                        } }""",
                    )) shouldContain """activeSide":"L"""
                    client.get("$base/api/tecons/${teCon.uuid}/runtime").bodyAsText() shouldContain "lever"
                    execute(GraphOperation(
                        """mutation { operateTeCon(id: "${teCon.uuid}", request: {leverId: "lever", side: L, actionType: RETURN}) { ok } }""",
                    )) shouldContain """ok":true"""
                } finally {
                    client.delete("$base/api/tecons/${teCon.uuid}")
                    teCons.definitions.remove(teCon.uuid)
                }
            }
        } finally {
            client.close()
            server.stop(0, 1000)
            components.close()
            waypointData.definitions.remove(waypoint.identifyName)
        }
    }

    test("cached rail queries finish without a game tick while mutations wait and run in order") {
        val dispatcher = ServerTickDispatcher()
        val rails = RailCacheData("dispatcher-test")
        val pos = PosInt(12, 64, 0)
        rails.replace(mapOf(pos to LargeRailData(pos, railMaps = emptyList())))
        val prepared = java.util.concurrent.LinkedBlockingQueue<String>()
        val first = Uuid.random().toString()
        val second = Uuid.random().toString()
        val components = testServerApplication(rails = rails, dispatcher = dispatcher) { _, tool, _ ->
            prepared.add(tool.name)
        }
        val graph = serverRoutes(components).getValue("/graphql")
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installWebCTCServerPlugins()
            routing {
                get("/test-session") {
                    call.sessions.set(UserSession("editor", Uuid.random()))
                    call.respondText("OK")
                }
                route("/graphql", graph.install(this))
            }
        }.start()
        val client = HttpClient(CIO) { install(HttpCookies) }
        try {
            withTimeout(10_000) {
                val base = "http://127.0.0.1:${server.engine.resolvedConnectors().single().port}"
                suspend fun execute(document: String) = client.post("$base/graphql") {
                    contentType(ContentType.Application.Json)
                    setBody(kotlinxJson.encodeToString(GraphOperation(document)))
                }.bodyAsText()

                execute("{ editRails { pos { x y } railMaps { length } } }") shouldContain """"x":12"""
                client.get("$base/test-session")
                coroutineScope {
                    val mutation = async {
                        execute(
                            """mutation {
                                first: startPositionSelection(target: "$first", tool: BLOCK)
                                second: startPositionSelection(target: "$second", tool: SIGNAL)
                            }""",
                        )
                    }
                    // An independent cache query completes even when the tick queue is idle.
                    execute("{ editRails { pos { x } } }") shouldContain """"x":12"""
                    mutation.isCompleted shouldBe false
                    prepared.isEmpty() shouldBe true
                    while (!mutation.isCompleted) {
                        dispatcher.runPending()
                        delay(5)
                    }
                    mutation.await() shouldContain """"second":true"""
                    prepared.toList() shouldBe listOf("BLOCK", "SIGNAL")
                }
            }
        } finally {
            client.close()
            server.stop(0, 1000)
            components.close()
        }
    }
})
