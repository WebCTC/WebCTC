package org.webctc.bootstrap

import net.minecraftforge.common.config.Configuration
import org.webctc.adapter.minecraft.readForgeServerConfiguration
import org.webctc.application.service.ServerWebLinks
import java.net.URL

internal class ServerWebConfiguration(val port: Int, val links: ServerWebLinks) {
    companion object {
        fun load(configuration: Configuration): ServerWebConfiguration {
            val publicIp = URL("http://checkip.amazonaws.com").openStream().bufferedReader().use { it.readLine() }
            val settings = readForgeServerConfiguration(configuration)
            val accessUrl = settings.accessUrl.ifEmpty { "http://${if (settings.useLocalhost) "localhost" else publicIp}" }
            val accessPort = if (settings.accessPort == 0) settings.portNumber else settings.accessPort
            return ServerWebConfiguration(settings.portNumber, ServerWebLinks(accessUrl, accessPort))
        }
    }
}
