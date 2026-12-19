package org.webctc.graphql.resolver

import com.apollographql.apollo.api.ExecutionContext
import kotlin.uuid.Uuid

internal data class PlayerContext(val uuid: Uuid) : ExecutionContext.Element {
    companion object Key : ExecutionContext.Key<PlayerContext>
    override val key: ExecutionContext.Key<*> get() = Key
}

internal fun ExecutionContext.requirePlayer(): Uuid = this[PlayerContext]?.uuid ?: error("Authentication required")
