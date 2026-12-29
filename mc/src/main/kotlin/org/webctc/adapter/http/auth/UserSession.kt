package org.webctc.adapter.http.auth

import io.ktor.server.auth.Principal
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
internal data class UserSession(val id: String, val uuid: Uuid) : Principal
