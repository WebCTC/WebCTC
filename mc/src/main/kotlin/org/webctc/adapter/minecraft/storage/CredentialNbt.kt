package org.webctc.adapter.minecraft.storage

import com.webauthn4j.authenticator.AuthenticatorImpl
import com.webauthn4j.converter.AttestedCredentialDataConverter
import com.webauthn4j.converter.util.ObjectConverter
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagList

internal fun readCredentials(nbt: NBTTagCompound, credentialCache: MutableMap<String, MutableList<StoredCredential>>) {
    credentialCache.clear()
    val tagList = nbt.getTagList("CredentialData", 10)
    for (i in 0 until tagList.tagCount()) {
        val tag = tagList.getCompoundTagAt(i)
        val id = tag.getString("uuid")
        val credentialList = tag.getTagList("credentials", 10)
        val authenticatorList = mutableListOf<StoredCredential>()
        (0 until credentialList.tagCount())
            .map { credentialList.getCompoundTagAt(it) }
            .forEach {
                val serializedAttestedCredentialData = it.getByteArray("attestedCredentialData")
                val serializedAttestationStatementEnvelope = it.getByteArray("attestationStatementEnvelope")
                val signCount = it.getLong("signCount")
                val timeStamp = it.getLong("timeStamp")

                val objectConverter = ObjectConverter()
                val attestedCredentialDataConverter = AttestedCredentialDataConverter(objectConverter)
                val attestedCredentialData =
                    attestedCredentialDataConverter.convert(serializedAttestedCredentialData)
                val attestationStatementEnvelope = objectConverter.cborConverter.readValue(
                    serializedAttestationStatementEnvelope,
                    AttestationStatementEnvelope::class.java
                )

                val authenticator = AuthenticatorImpl(
                    attestedCredentialData,
                    attestationStatementEnvelope?.attestationStatement,
                    signCount
                )

                authenticatorList += StoredCredential(authenticator, signCount, timeStamp)
            }
        credentialCache[id] = authenticatorList
    }
}

internal fun writeCredentials(nbt: NBTTagCompound, credentialCache: Map<String, List<StoredCredential>>) {
    val tagList = NBTTagList()
    credentialCache.forEach {
        val tag = NBTTagCompound()
        tag.setString("uuid", it.key)
        val credentialList = NBTTagList()
        it.value.forEach {
            val credential = NBTTagCompound()
            val objectConverter = ObjectConverter()

            credential.setByteArray(
                "attestedCredentialData",
                AttestedCredentialDataConverter(objectConverter).convert(it.authenticator.attestedCredentialData)
            )

            credential.setByteArray(
                "attestationStatementEnvelope",
                objectConverter.cborConverter.writeValueAsBytes(
                    AttestationStatementEnvelope(it.authenticator.attestationStatement)
                )
            )
            credential.setLong("signCount", it.signCount)

            credential.setLong("timeStamp", it.timeStamp)

            credentialList.appendTag(credential)
        }
        tag.setTag("credentials", credentialList)
        tagList.appendTag(tag)
    }
    nbt.setTag("CredentialData", tagList)
}
