package org.MrurBo.smcPackwizvalidate.common

import com.google.gson.JsonParser
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.util.Identifier
import net.minecraft.util.Pair
import org.slf4j.LoggerFactory
import java.nio.file.Files

object Common {
    private val logger = LoggerFactory.getLogger("smc-packwizvalidate-client")
    val channel: Identifier = Identifier("smc", "packwiz_hash_check")

    fun readPackwizHashes(): Pair<String, String>? {
        val path = FabricLoader.getInstance().gameDir.resolve("packwiz.json")
        if (!Files.exists(path)) {
            logger.warn("packwiz.json not found at {}", path)
            return null
        }
        val reader = Files.newBufferedReader(path)
        val json = JsonParser.parseReader(reader).asJsonObject
        val packFileHash = json.getAsJsonObject("packFileHash").get("value").asString
        val indexFileHash = json.getAsJsonObject("indexFileHash").get("value").asString

        logger.info("Loaded packwiz hashes from {}", path)

        return Pair(packFileHash, indexFileHash)
    }
}