package org.webctc.adapter.http.auth

import io.kotest.core.spec.style.FunSpec
import kotlinx.coroutines.Dispatchers
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.*
import org.webctc.adapter.http.installWebCTCServerPlugins
import org.webctc.application.service.LoginIdentity
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.adapter.minecraft.storage.CredentialData
import kotlin.uuid.Uuid

class AuthRouteCompatibilityTest : FunSpec({
    test("the game login key still creates a session once and preserves the WebAuthn challenge route") {
        val player = LoginIdentity("fixture player", Uuid.random())
        val loginKeys = PlayerLoginKeys()
        val key = loginKeys.issue(player)
        val routes = AuthRouter(loginKeys, CredentialData("test-credentials").store(Dispatchers.Unconfined))
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installWebCTCServerPlugins()
            routing { route("/auth", routes.install(this)) }
        }.start()
        val client = HttpClient(CIO) {
            followRedirects = false
            install(HttpCookies)
        }
        try {
            val base = "http://127.0.0.1:${server.engine.resolvedConnectors().single().port}"
            val challenge = client.post("$base/auth/webauthn/auth-challenge") {
                header(HttpHeaders.Origin, base)
            }
            challenge.status shouldBe HttpStatusCode.OK
            challenge.bodyAsText() shouldContain "127.0.0.1"

            val login = client.get("$base/auth/mc-session-login?key=$key") {
                header(HttpHeaders.UserAgent, "Mozilla/5.0")
            }
            login.status shouldBe HttpStatusCode.Found
            login.headers[HttpHeaders.Location] shouldBe "/p/account"
            client.get("$base/auth/profile").bodyAsText() shouldContain player.uuid.toString()

            client.get("$base/auth/mc-session-login?key=$key") {
                header(HttpHeaders.UserAgent, "Mozilla/5.0")
            }.status shouldBe HttpStatusCode.Unauthorized
        } finally {
            client.close()
            server.stop(0, 1000)
            loginKeys.consume(key)
        }
    }
})
