package org.webctc.adapter.http

import io.ktor.serialization.kotlinx.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.compression.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.response.*
import io.ktor.server.sessions.*
import io.ktor.server.websocket.*
import io.ktor.websocket.WebSocketDeflateExtension
import org.webctc.common.types.kotlinxJson
import org.webctc.adapter.http.auth.WebAuthnChallenge
import java.security.SecureRandom
import kotlin.time.Duration.Companion.seconds
import org.webctc.adapter.http.auth.UserSession

internal fun Application.installWebCTCServerPlugins() {
    install(Compression)
    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 5.seconds
        contentConverter = KotlinxWebsocketSerializationConverter(kotlinxJson)
        extensions {
            install(WebSocketDeflateExtension) {
                compressIfBiggerThan(1024)
                maxInflatedFrameSize = 1024 * 1024
            }
        }
    }
    install(ContentNegotiation) {
        json(kotlinxJson)
    }
    val secretEncryptKey = SecureRandom.getInstanceStrong().generateSeed(16)
    val secretSignKey = SecureRandom.getInstanceStrong().generateSeed(16)
    install(Sessions) {
        cookie<UserSession>("user-session", SessionStorageMemory()) {
            cookie.path = "/"
            cookie.maxAgeInSeconds = 60 * 60 * 6
            transform(SessionTransportTransformerEncrypt(secretEncryptKey, secretSignKey))
        }
        cookie<WebAuthnChallenge>("webauthn-challenge", SessionStorageMemory()) {
            transform(SessionTransportTransformerEncrypt(secretEncryptKey, secretSignKey))
        }
    }
    install(Authentication) {
        session<UserSession>("auth-session") {
            validate { session ->
                if (session.uuid.toString().isNotEmpty()) session else null
            }
            challenge {
                call.respondRedirect("/login")
            }
        }
    }
}
