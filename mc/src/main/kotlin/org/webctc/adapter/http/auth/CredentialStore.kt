package org.webctc.adapter.http.auth

import com.webauthn4j.authenticator.Authenticator
import kotlin.uuid.Uuid

internal interface CredentialStore {
    suspend fun register(uuid: Uuid, authenticator: Authenticator)
    suspend fun find(uuid: Uuid, credentialId: ByteArray): Authenticator?
    suspend fun recordAuthentication(uuid: Uuid, credentialId: ByteArray, counter: Long)
}
