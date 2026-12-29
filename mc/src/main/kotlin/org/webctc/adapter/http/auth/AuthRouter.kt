package org.webctc.adapter.http.auth

import org.koin.core.annotation.Singleton
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import org.webctc.common.types.mc.PlayerPrincipal
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.adapter.http.AbstractRouter

@Singleton
internal class AuthRouter(
    private val loginKeys: PlayerLoginKeys,
    private val credentials: CredentialStore,
) : AbstractRouter() {
    override fun install(application: Route): Route.() -> Unit {
        return {
            get("/mc-session-login") {
                val ua = call.request.headers["User-Agent"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                if (!ua.contains("Mozilla", ignoreCase = true)) return@get call.respond(HttpStatusCode.BadRequest)
                call.request.queryParameters["key"]?.let {
                    loginKeys.consume(it)
                        ?.let { (name, uuid) -> UserSession(name, uuid) }
                        ?.let { session ->
                            call.sessions.set(session)
                            call.respondRedirect("/p/account")
                        }
                }
                call.respondText("Login failed", status = HttpStatusCode.Unauthorized)
            }
            route("/webauthn") {
                authChallenge("/auth-challenge")
                authenticate("/authenticate", credentials)
            }

            authenticate("auth-session") {
                get("/profile") {
                    val principal = call.principal<UserSession>()!!
                    val profile = PlayerPrincipal(principal.id, principal.uuid.toString())
                    call.respond(profile)
                }

                route("/webauthn") {
                    challenge("/challenge")
                    register("/register", credentials)
                }
            }
        }
    }
}
