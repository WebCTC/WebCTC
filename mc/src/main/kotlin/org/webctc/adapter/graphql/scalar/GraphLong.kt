package org.webctc.adapter.graphql.scalar

import com.apollographql.apollo.api.json.ApolloJsonElement
import com.apollographql.apollo.api.json.JsonNumber
import com.apollographql.apollo.ast.GQLIntValue
import com.apollographql.apollo.ast.GQLValue
import com.apollographql.apollo.execution.Coercing
import com.apollographql.execution.annotation.GraphQLName
import com.apollographql.execution.annotation.GraphQLScalar

@GraphQLName("Long")
@GraphQLScalar(LongCoercing::class)
typealias GraphLong = Long

internal object LongCoercing : Coercing<Long> {
    override fun serialize(internalValue: Long) = JsonNumber(internalValue.toString())
    override fun deserialize(value: ApolloJsonElement): Long = when (value) {
        is Int -> value.toLong()
        is Long -> value
        is JsonNumber -> value.value.toLong()
        is String -> value.toLong()
        else -> error("Expected a 64-bit integer")
    }

    override fun parseLiteral(value: GQLValue) = (value as GQLIntValue).value.toLong()
}
