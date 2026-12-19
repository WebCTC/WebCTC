package org.webctc.application.service

/** The URLs advertised to players by the game, including a configured reverse proxy address. */
internal class ServerWebLinks(accessUrl: String, port: Int?) {
    private val origin = buildString {
        append(accessUrl)
        val https = accessUrl.startsWith("https://")
        if (!(port == 80 && !https || port == 443 && https)) append(":$port")
    }

    val swagger: String get() = "$origin/swagger"
    fun login(key: String): String = "$origin/auth/mc-session-login?key=$key"
}
