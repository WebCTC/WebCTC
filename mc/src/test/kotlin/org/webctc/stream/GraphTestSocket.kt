package org.webctc.stream

import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.websocket.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.webctc.common.types.GRAPHQL_WS_PROTOCOL
import org.webctc.common.types.GraphSocketMessage
import org.webctc.common.types.StateSubscription
import org.webctc.common.types.kotlinxJson

internal suspend fun HttpClient.graphSocket(base: String, block: suspend DefaultClientWebSocketSession.() -> Unit) {
    webSocket(base.substringBefore("/api/") + "/graphql", {
        header(HttpHeaders.SecWebSocketProtocol, GRAPHQL_WS_PROTOCOL)
    }) {
        graphSend(GraphSocketMessage("connection_init"))
        graphRead().type shouldBe "connection_ack"
        block()
    }
}

internal suspend fun DefaultClientWebSocketSession.graphSend(message: GraphSocketMessage) {
    send(Frame.Text(kotlinxJson.encodeToString(message)))
}

internal suspend fun DefaultClientWebSocketSession.graphRead() =
    kotlinxJson.decodeFromString<GraphSocketMessage>((incoming.receive() as Frame.Text).readText())

internal suspend fun DefaultClientWebSocketSession.graphOperation(id: String, operation: GraphOperation) {
    graphSend(GraphSocketMessage("subscribe", id, kotlinxJson.encodeToJsonElement(operation)))
}

internal suspend inline fun <reified K> DefaultClientWebSocketSession.graphSubscribe(
    field: StateSubscriptionField,
    request: StateSubscription<K>,
    target: String? = null,
    tool: String? = null,
) = graphOperation("state", field.operation(kotlinxJson.encodeToJsonElement(request), target, tool))

internal inline fun <reified T> decodeGraphFrame(text: String, field: StateSubscriptionField): T =
    decodeGraphResult(kotlinxJson.decodeFromString(text), field.field)

internal inline fun <reified T> decodeGraphResult(message: GraphSocketMessage, field: String): T {
    withClue(message.payload.toString()) { message.type shouldBe "next" }
    val response = message.payload!!.jsonObject
    response["errors"].shouldBeNull()
    return kotlinxJson.decodeFromJsonElement(response.getValue("data").jsonObject.getValue(field))
}

internal suspend inline fun <reified T> DefaultClientWebSocketSession.graphNext(field: StateSubscriptionField): T =
    decodeGraphResult(graphRead(), field.field)

@Serializable
internal data class GraphOperation(val query: String, val variables: JsonObject? = null, val operationName: String? = null)

private const val railPointSelection = "blockX blockY blockZ switchType direction height posX posY posZ"
private const val railValueSelection =
    "value { pos { x y z } isTrainOnRail turning railMaps { startRP { $railPointSelection } " +
        "endRP { $railPointSelection } length isNotActive neighborPos { startRP { x y z } endRP { x y z } } } }"

internal enum class StateSubscriptionField(
    val field: String,
    private val inputType: String,
    private val keySelection: String,
    private val valueSelection: String = "value",
) {
    RAILS("rails", "PositionSubscription", "key { x y z }", railValueSelection),
    SIGNALS("signals", "PositionSubscription", "key { x y z }", "value { pos { x y z } rotation signalLevel blockDirection modelName }"),
    FORMATIONS("formations", "FormationSubscription", "key", "value { id carCount driver speed controlCar { pos { x y z } name driver doorOpen } }"),
    RAIL_GROUPS("railGroups", "RailGroupSubscription", "key", "value { uuid locked reserved trainOnRail trainName }"),
    POSITIONS("positions", "PositionSubscription", "key { x y z }");

    fun operation(request: JsonElement, target: String? = null, tool: String? = null): GraphOperation {
        val variables = mutableMapOf("request" to request)
        val selectionArgs = if (this == POSITIONS) {
            variables["target"] = JsonPrimitive(requireNotNull(target))
            variables["tool"] = JsonPrimitive(requireNotNull(tool))
            ", target: \$target, tool: \$tool"
        } else ""
        val declarations = if (this == POSITIONS) ", \$target: ID!, \$tool: PositionTool!" else ""
        return GraphOperation(
            "subscription(\$request: $inputType!$declarations) { " +
                "$field(request: \$request$selectionArgs) { epoch snapshot entries { $keySelection seq $valueSelection } } }",
            JsonObject(variables),
        )
    }
}

internal fun startPositionSelection(target: String, tool: String) = GraphOperation(
    "mutation(\$target: ID!, \$tool: PositionTool!) { startPositionSelection(target: \$target, tool: \$tool) }",
    JsonObject(mapOf("target" to JsonPrimitive(target), "tool" to JsonPrimitive(tool))),
)
