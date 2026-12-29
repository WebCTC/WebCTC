package org.webctc.adapter.http.auth

import com.webauthn4j.WebAuthnManager
import com.webauthn4j.authenticator.AuthenticatorImpl
import com.webauthn4j.data.*
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier
import com.webauthn4j.data.client.Origin
import com.webauthn4j.data.client.challenge.DefaultChallenge
import com.webauthn4j.server.ServerProperty
import com.webauthn4j.util.Base64UrlUtil
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import org.webctc.common.types.webauthn.*
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable
internal data class WebAuthnChallenge(val base64Value: String)

internal fun Route.challenge(path: String) {
    post(path) {
        val challenge = DefaultChallenge()
        val base64Challenge = Base64UrlUtil.encodeToString(challenge.value)


        val headerOrigin = call.request.header(HttpHeaders.Origin) ?: return@post
        val origin = Origin.create(headerOrigin)

        val session = call.principal<UserSession>()

        val query = call.request.queryParameters

        val uuid = session?.uuid ?: Uuid.parse(query["uuid"]!!)

        val webAuthnPublicKey = WebAuthnRegistrationOption(
            base64Challenge,
            WebAuthnRP("WebCTC", origin.host!!),
            WebAuthnUser(
                name = session?.id ?: "",
                id = Base64UrlUtil.encodeToString(uuid.toString().toByteArray())
            ),
            listOf(
                WebAuthnPubKeyCredParams("public-key", -7),
                WebAuthnPubKeyCredParams("public-key", -257)
            )
        )

        call.sessions.set(WebAuthnChallenge(base64Challenge))
        call.respond(webAuthnPublicKey)
    }
}

internal fun Route.authChallenge(path: String) {
    post(path) {
        val challenge = DefaultChallenge()
        val base64Challenge = Base64UrlUtil.encodeToString(challenge.value)

        val headerOrigin = call.request.header(HttpHeaders.Origin) ?: return@post
        val origin = Origin.create(headerOrigin)

        val webAuthnPublicKey = WebAuthnAuthenticationOption(
            base64Challenge,
            origin.host!!,
        )

        call.sessions.set(WebAuthnChallenge(base64Challenge))
        call.respond(webAuthnPublicKey)
    }
}

val webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager()

internal fun Route.register(path: String, credentials: CredentialStore) {
    post(path) {
        try {
            val session = call.principal<UserSession>()!!
            val challenge = call.sessions.get<WebAuthnChallenge>()!!
            call.sessions.clear<WebAuthnChallenge>()

            val registration = call.receive<WebAuthnRegistration>()

            val registrationRequest = RegistrationRequest(
                Base64UrlUtil.decode(registration.attestationObject),
                Base64UrlUtil.decode(registration.clientDataJSON)
            )

            val headerOrigin = call.request.header(HttpHeaders.Origin) ?: return@post
            val origin = Origin.create(headerOrigin)

            val registrationParams = RegistrationParameters(
                ServerProperty(
                    origin,
                    origin.host!!,
                    DefaultChallenge(challenge.base64Value),
                    null
                ),
                listOf(
                    PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256),
                    PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.RS256),
                ),
                true
            )

            val registrationData = webAuthnManager.parse(registrationRequest)
            webAuthnManager.validate(registrationData, registrationParams)

            val authenticator = AuthenticatorImpl(
                registrationData.attestationObject!!.authenticatorData.attestedCredentialData!!,
                registrationData.attestationObject!!.attestationStatement,
                registrationData.attestationObject!!.authenticatorData.signCount
            )

            val uuid = Uuid.parse(session.uuid.toString())

            credentials.register(uuid, authenticator)

            call.respond(HttpStatusCode.OK)

        } catch (e: Exception) {
            e.printStackTrace()
            call.respond(HttpStatusCode.Unauthorized)
        }
    }
}

internal fun Route.authenticate(path: String, credentials: CredentialStore) {
    post(path) {
        try {
            val challenge = call.sessions.get<WebAuthnChallenge>()!!
            call.sessions.clear<WebAuthnChallenge>()

            val authentication = call.receive<WebAuthnAuthentication>()

            val decodedUserHandle = authentication.userHandle?.let { Base64UrlUtil.decode(it) }

            val uuid = decodedUserHandle?.joinToString("") { it.toInt().toChar().toString() }

            if (uuid == null) {
                call.respond(HttpStatusCode.Unauthorized)
                return@post
            }

            val player = Uuid.parse(uuid)
            val credentialId = Base64UrlUtil.decode(authentication.id)
            val authenticator = credentials.find(player, credentialId)

            if (authenticator == null) {
                call.respond(HttpStatusCode.Unauthorized)
                return@post
            }

            val authenticationRequest = AuthenticationRequest(
                authenticator.attestedCredentialData.credentialId,
                decodedUserHandle,
                Base64UrlUtil.decode(authentication.authenticatorData),
                Base64UrlUtil.decode(authentication.clientDataJSON),
                Base64UrlUtil.decode(authentication.signature),
            )

            val headerOrigin = call.request.header(HttpHeaders.Origin) ?: return@post
            val origin = Origin.create(headerOrigin)

            val authenticationParams = AuthenticationParameters(
                ServerProperty(
                    origin,
                    origin.host!!,
                    DefaultChallenge(challenge.base64Value),
                    null
                ),
                authenticator,
                null,
                true
            )

            val authenticationData = webAuthnManager.parse(authenticationRequest)
            webAuthnManager.validate(authenticationData, authenticationParams)

            credentials.recordAuthentication(player, credentialId, authenticator.counter)

            call.sessions.set(UserSession("", player))

            call.respond(HttpStatusCode.OK)
        } catch (e: Exception) {
            e.printStackTrace()
            call.respond(HttpStatusCode.Unauthorized)
        }
    }
}