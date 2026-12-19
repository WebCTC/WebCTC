package org.webctc.adapter.minecraft

import jp.ngt.ngtlib.util.NGTUtil
import net.minecraftforge.common.config.Configuration

internal data class ForgeServerConfiguration(
    val portNumber: Int,
    val accessUrl: String,
    val accessPort: Int,
    val useLocalhost: Boolean,
)

internal fun readForgeServerConfiguration(cfg: Configuration): ForgeServerConfiguration {
    cfg.load()
    val port = cfg["Network", "port number", 8080]
    port.comment = "Port number used by WebCTC"
    val url = cfg["Network", "access url", ""]
    url.comment = "eg. http(s)://example.com. if null, display your machine GLOBAL IP address."
    val accessPort = cfg["Network", "access port", 0]
    accessPort.comment = "if 0, display webctc port number, else display this number"
    val settings = ForgeServerConfiguration(port.int, url.string, accessPort.int, url.string.isEmpty() && NGTUtil.isSMP())
    cfg.save()
    return settings
}
