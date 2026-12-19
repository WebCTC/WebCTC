package org.webctc.graphql.resolver

import com.apollographql.execution.annotation.GraphQLQuery

@GraphQLQuery
internal object Query {
    val subscriptionService: Boolean = true
}
