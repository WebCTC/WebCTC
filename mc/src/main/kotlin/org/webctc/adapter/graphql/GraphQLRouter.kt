package org.webctc.adapter.graphql

import org.koin.core.annotation.Singleton
import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.apollo.ast.*
import com.apollographql.apollo.execution.*
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.sessions.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import okio.Buffer
import org.webctc.adapter.http.auth.UserSession
import org.webctc.adapter.http.AbstractRouter
import org.webctc.common.types.*
import org.webctc.adapter.graphql.generated.WebctcExecutableSchemaBuilder
import org.webctc.adapter.graphql.generated.webctcSchemaDocument
import org.webctc.adapter.graphql.resolver.Mutation
import org.webctc.adapter.graphql.resolver.Query
import org.webctc.adapter.graphql.resolver.Subscription
import org.webctc.adapter.graphql.resolver.PlayerContext
import java.net.URI

@Singleton
internal class GraphQLRouter(
    private val query: Query,
    private val mutation: Mutation,
    private val subscription: Subscription,
    private val operationDispatcher: CoroutineDispatcher,
) : AbstractRouter() {

    private val graph by lazy { buildGraph() }

    override fun install(application: Route): Route.() -> Unit = {
        post {
            if (!call.hasSameOrigin()) return@post call.respond(HttpStatusCode.Forbidden)
            if (!call.request.contentType().match(ContentType.Application.Json)) {
                return@post call.respond(HttpStatusCode.UnsupportedMediaType)
            }
            val request = Buffer().writeUtf8(call.receiveText()).parseAsGraphQLRequest().getOrNull()
                ?: return@post call.respond(HttpStatusCode.BadRequest)
            val type = runCatching { request.checkedOperationType() }.getOrNull()
            if (type == null || type == "subscription") return@post call.respond(HttpStatusCode.BadRequest)
            val context = call.sessions.get<UserSession>()?.let { PlayerContext(it, editorRequest = true) }
                ?: ExecutionContext.Empty
            val response = graph.executeOperation(operationDispatcher, type, request, context)
            call.respondText(response.toPayload().toString(), ContentType.Application.Json)
        }
        webSocket(protocol = GRAPHQL_WS_PROTOCOL) {
            if (!call.hasSameOrigin()) {
                close(CloseReason(4403, "Origin forbidden"))
                return@webSocket
            }
            runGraphSocket(graph, call.sessions.get<UserSession>(), operationDispatcher)
        }
    }

    private fun buildGraph(): ExecutableSchema {
        // The 0.1.2 generator includes built-ins; the 5.2 engine supplies them itself.
        val builtins = builtinDefinitions().filterIsInstance<GQLNamed>().map { it.name }.toSet()
        val schema = webctcSchemaDocument.copy(
            definitions = webctcSchemaDocument.definitions.filter { (it as? GQLNamed)?.name !in builtins },
        )
        return WebctcExecutableSchemaBuilder()
            .schema(schema)
            .queryRoot { query }
            .mutationRoot { mutation }
            .subscriptionRoot { subscription }
            .build()
    }
}

private suspend fun WebSocketServerSession.runGraphSocket(
    graph: ExecutableSchema,
    session: UserSession?,
    operationDispatcher: CoroutineDispatcher,
) = coroutineScope {
    suspend fun readMessage(): GraphSocketMessage? {
        val frame = incoming.receiveCatching().getOrNull() ?: return null
        if (frame is Frame.Text) {
            runCatching { kotlinxJson.decodeFromString<GraphSocketMessage>(frame.readText()) }.getOrNull()?.let { return it }
        }
        close(CloseReason(4400, "Invalid message"))
        return null
    }
    suspend fun write(message: GraphSocketMessage) = send(Frame.Text(kotlinxJson.encodeToString(message)))

    suspend fun runOperation(id: String, request: GraphQLRequest) {
        try {
            val operationType = request.checkedOperationType()
            val context = session?.let(::PlayerContext) ?: ExecutionContext.Empty
            if (operationType == "subscription") {
                val subscriptionError = graph.subscribe(request, context).firstOrNull { event ->
                    when (event) {
                        is SubscriptionResponse -> {
                            write(GraphSocketMessage("next", id, event.response.toPayload()))
                            false
                        }
                        is SubscriptionError -> {
                            val errors = event.errors.map { error ->
                                buildJsonObject { put("message", error.message) }
                            }
                            write(GraphSocketMessage("error", id, JsonArray(errors)))
                            true
                        }
                    }
                }
                if (subscriptionError != null) return
            } else {
                val response = graph.executeOperation(operationDispatcher, operationType, request, context)
                write(GraphSocketMessage("next", id, response.toPayload()))
            }
            write(GraphSocketMessage("complete", id))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            write(GraphSocketMessage("error", id, graphError("Operation failed")))
        }
    }

    val initialised = try {
        withTimeout(10_000) {
            var message = readMessage()
            while (message?.type == "ping" || message?.type == "pong") {
                if (message.type == "ping") write(GraphSocketMessage("pong", payload = message.payload))
                message = readMessage()
            }
            message?.type
        }
    } catch (_: TimeoutCancellationException) {
        close(CloseReason(4408, "Connection initialisation timeout"))
        return@coroutineScope
    } ?: return@coroutineScope
    if (initialised != "connection_init") {
        close(CloseReason(4401, "Connection not initialised"))
        return@coroutineScope
    }
    write(GraphSocketMessage("connection_ack"))
    val operations = mutableMapOf<String, Job>()
    try {
        while (true) {
            val message = readMessage() ?: break
            val id = message.id
            when (message.type) {
                "ping" -> write(GraphSocketMessage("pong", payload = message.payload))
                "pong" -> Unit
                "connection_init" -> {
                    close(CloseReason(4429, "Too many initialisation requests"))
                    break
                }
                "complete" -> if (id != null) operations.remove(id)?.cancelAndJoin()
                "subscribe" -> {
                    operations.entries.removeAll { it.value.isCompleted }
                    val request = message.payload?.let {
                        Buffer().writeUtf8(it.toString()).parseAsGraphQLRequest().getOrNull()
                    }
                    if (id.isNullOrEmpty() || request == null) {
                        close(CloseReason(4400, "Invalid subscribe message"))
                        break
                    }
                    if (id in operations) {
                        close(CloseReason(4409, "Subscriber already exists"))
                        break
                    }
                    if (operations.size >= 32) {
                        write(GraphSocketMessage("error", id, graphError("Too many active operations")))
                        continue
                    }
                    operations[id] = launch { runOperation(id, request) }
                }
                else -> {
                    close(CloseReason(4400, "Unknown message type"))
                    break
                }
            }
        }
    } finally {
        operations.values.forEach { it.cancel() }
    }
}

private fun GraphQLResponse.toPayload(): JsonElement = Buffer().let {
    serialize(it)
    kotlinxJson.parseToJsonElement(it.readUtf8())
}

private fun GraphQLRequest.checkedOperationType(): String {
    val query = requireNotNull(document)
    require(query.length <= 32_768) { "GraphQL document is too large" }
    val parsed = query.toGQLDocument()
    val operation = parsed.definitions.filterIsInstance<GQLOperationDefinition>()
        .single { operationName == null || it.name == operationName }
    val fragments = parsed.definitions.filterIsInstance<GQLFragmentDefinition>().associateBy { it.name }
    var nodes = 0
    fun checkSelections(selections: List<GQLSelection>, depth: Int) {
        require(depth <= 16) { "GraphQL selection is too deep" }
        for (selection in selections) {
            require(++nodes <= 500) { "GraphQL selection is too large" }
            when (selection) {
                is GQLField -> if (selection.selections.isNotEmpty()) checkSelections(selection.selections, depth + 1)
                is GQLInlineFragment -> checkSelections(selection.selections, depth + 1)
                is GQLFragmentSpread -> fragments[selection.name]?.let { checkSelections(it.selections, depth + 1) }
            }
        }
    }
    checkSelections(operation.selections, 0)
    return operation.operationType
}

private fun graphError(message: String) = JsonArray(listOf(buildJsonObject { put("message", message) }))

private fun ApplicationCall.hasSameOrigin(): Boolean {
    val origin = request.headers[HttpHeaders.Origin] ?: return true
    return runCatching {
        val uri = URI(origin)
        uri.scheme in setOf("http", "https") && uri.rawAuthority.equals(request.headers[HttpHeaders.Host], ignoreCase = true)
    }.getOrDefault(false)
}

private suspend fun ExecutableSchema.executeOperation(
    dispatcher: CoroutineDispatcher,
    operationType: String,
    request: GraphQLRequest,
    context: ExecutionContext,
): GraphQLResponse = if (operationType == "mutation") {
    // Keep the complete mutation on the game thread so its fields execute in order.
    withContext(dispatcher) { execute(request, context) }
} else {
    execute(request, context)
}
