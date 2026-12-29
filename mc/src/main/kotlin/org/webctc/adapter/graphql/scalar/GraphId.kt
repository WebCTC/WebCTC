package org.webctc.adapter.graphql.scalar

import com.apollographql.apollo.api.json.ApolloJsonElement
import com.apollographql.apollo.api.json.JsonNumber
import com.apollographql.apollo.ast.GQLIntValue
import com.apollographql.apollo.ast.GQLStringValue
import com.apollographql.apollo.ast.GQLValue
import com.apollographql.apollo.execution.Coercing
import com.apollographql.execution.annotation.GraphQLName
import com.apollographql.execution.annotation.GraphQLScalar

@GraphQLName("ID")
@GraphQLScalar(IdCoercing::class)
typealias GraphId = String

internal object IdCoercing : Coercing<String> {
    override fun serialize(internalValue: String) = internalValue
    override fun deserialize(value: ApolloJsonElement): String = when (value) {
        is String -> value
        is Int, is Long -> value.toString()
        is JsonNumber -> value.value.toLong().toString()
        else -> error("Expected an ID")
    }

    override fun parseLiteral(value: GQLValue): String = when (value) {
        is GQLStringValue -> value.value
        is GQLIntValue -> value.value
        else -> error("Expected an ID")
    }
}
