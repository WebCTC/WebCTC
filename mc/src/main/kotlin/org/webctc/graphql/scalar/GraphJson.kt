package org.webctc.graphql.scalar

import com.apollographql.apollo.api.AnyAdapter
import com.apollographql.apollo.api.CustomScalarAdapters
import com.apollographql.apollo.api.json.ApolloJsonElement
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.ast.GQLValue
import com.apollographql.apollo.execution.Coercing
import com.apollographql.execution.annotation.GraphQLName
import com.apollographql.execution.annotation.GraphQLScalar
import kotlinx.serialization.json.Json
import okio.Buffer
import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.rail.IRailMapData

@GraphQLName("JSON")
@GraphQLScalar(JsonCoercing::class)
internal typealias GraphJson = IRailMapData

internal object JsonCoercing : Coercing<IRailMapData> {
    override fun serialize(internalValue: IRailMapData): ApolloJsonElement =
        AnyAdapter.fromJson(
            Buffer().writeUtf8(graphJson.encodeToString(internalValue)).jsonReader(),
            CustomScalarAdapters.Empty,
        )

    override fun deserialize(value: ApolloJsonElement): IRailMapData = error("JSON is an output scalar")
    override fun parseLiteral(value: GQLValue): IRailMapData = error("JSON is an output scalar")
}

private val graphJson = Json(kotlinxJson) { encodeDefaults = true }
