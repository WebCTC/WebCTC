package org.webctc.adapter.graphql.resolver

import com.apollographql.apollo.api.ExecutionContext
import kotlin.uuid.Uuid
import org.webctc.adapter.http.auth.UserSession

internal data class PlayerContext(val session: UserSession, val editorRequest: Boolean = false) : ExecutionContext.Element {
    companion object Key : ExecutionContext.Key<PlayerContext>
    override val key: ExecutionContext.Key<*> get() = Key
}

internal fun ExecutionContext.requirePlayer(): Uuid = requireSession().uuid

private fun ExecutionContext.requireSession() = this[PlayerContext]?.session ?: error("Authentication required")

internal fun ExecutionContext.requireEditorSession(): UserSession {
    val player = this[PlayerContext] ?: error("Authentication required")
    check(player.editorRequest) { "Editor mutations require an HTTP request" }
    return player.session
}
