package org.webctc.common.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

const val GRAPHQL_WS_PROTOCOL = "graphql-transport-ws"

@Serializable
data class GraphSocketMessage(val type: String, val id: String? = null, val payload: JsonElement? = null)
