package org.webctc.adapter.minecraft.storage

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.webauthn4j.authenticator.Authenticator
import com.webauthn4j.data.attestation.statement.AttestationStatement
import kotlinx.serialization.Serializable
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.WorldSavedData
import kotlin.uuid.Uuid
import org.webctc.adapter.http.auth.CredentialStore
import com.webauthn4j.authenticator.AuthenticatorImpl
import com.webauthn4j.converter.AttestedCredentialDataConverter
import com.webauthn4j.converter.util.ObjectConverter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

class CredentialData(mapName: String) : WorldSavedData(mapName) {
    private val credentialCache = mutableMapOf<String, MutableList<StoredCredential>>()

    internal fun store(dispatcher: CoroutineDispatcher): CredentialStore = object : CredentialStore {
        override suspend fun register(uuid: Uuid, authenticator: Authenticator) = withContext(dispatcher) {
            credentialCache.getOrPut(uuid.toString()) { mutableListOf() } += StoredCredential(authenticator.detached(), 0)
            markDirty()
        }

        override suspend fun find(uuid: Uuid, credentialId: ByteArray): Authenticator? = withContext(dispatcher) {
            credential(uuid, credentialId)?.authenticator?.detached()
        }

        override suspend fun recordAuthentication(uuid: Uuid, credentialId: ByteArray, counter: Long) =
            withContext(dispatcher) {
                val stored = credential(uuid, credentialId) ?: return@withContext
                stored.authenticator.counter = maxOf(stored.authenticator.counter, counter)
                stored.signCount++
                markDirty()
            }
    }

    private fun credential(uuid: Uuid, credentialId: ByteArray): StoredCredential? =
        credentialCache[uuid.toString()]?.find { it.authenticator.attestedCredentialData.credentialId.contentEquals(credentialId) }

    private fun Authenticator.detached(): Authenticator {
        val converter = ObjectConverter()
        val attested = AttestedCredentialDataConverter(converter)
        val statement = converter.cborConverter.readValue(
            converter.cborConverter.writeValueAsBytes(AttestationStatementEnvelope(attestationStatement)),
            AttestationStatementEnvelope::class.java,
        )
        return AuthenticatorImpl(
            attested.convert(attested.convert(attestedCredentialData)),
            statement?.attestationStatement,
            counter,
        )
    }

    override fun readFromNBT(nbt: NBTTagCompound) = readCredentials(nbt, credentialCache)

    override fun writeToNBT(nbt: NBTTagCompound) = writeCredentials(nbt, credentialCache)
}

internal data class StoredCredential(
    val authenticator: Authenticator,
    var signCount: Long,
    val timeStamp: Long = System.currentTimeMillis(),
)

@Serializable
internal class AttestationStatementEnvelope @JsonCreator constructor(
    @field:JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXTERNAL_PROPERTY,
        property = "fmt"
    ) @field:JsonProperty("attStmt") @param:JsonProperty(
        "attStmt"
    ) val attestationStatement: AttestationStatement?
) {
    @get:JsonProperty("fmt")
    val format: String?
        get() = attestationStatement?.format
}