package org.webctc.application.service

import kotlin.uuid.Uuid

internal class PlayerLoginKeys {
    private val sessions = mutableMapOf<String, LoginIdentity>()

    @Synchronized
    fun consume(key: String): LoginIdentity? = sessions.remove(key)

    @Synchronized
    fun issue(identity: LoginIdentity): String {
        val key = (0..15).map { (('a'..'z') + ('A'..'Z') + ('0'..'9')).random() }.joinToString("")
        sessions[key] = identity
        return key
    }

    @Synchronized
    fun clear() = sessions.clear()
}

internal data class LoginIdentity(val name: String, val uuid: Uuid)
