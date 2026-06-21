package org.MrurBo.smcPackwizvalidate

import com.google.gson.JsonParser
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.text.Text
import net.minecraft.util.Identifier
import net.minecraft.util.Pair
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object SmcPackwizvalidate : ModInitializer {
    val channel: Identifier = Identifier("smc", "packwiz_hash_check")
    private val pendingPlayers : MutableMap<UUID, Int> = kotlin.collections.mutableMapOf<UUID, Int>()
    private const val timeoutTicks = 200

    override fun onInitialize() {
        registerServerNetworking()
    }

    fun readPackwizHashes(): Pair<String, String>? {
        val path = FabricLoader.getInstance().gameDir.resolve("packwiz.json")
        if (!Files.exists(path)) return null
        val reader =Files.newBufferedReader(path)
        val json = JsonParser.parseReader(reader).asJsonObject
        val packFileHash = json.getAsJsonObject("packFileHash").get("value").asString
        val indexFileHash = json.getAsJsonObject("indexFileHash").get("value").asString

        return Pair(packFileHash, indexFileHash)
    }

    private fun noPackwizFileKickText(): Text {
        return Text.literal("This server requires the modpack.\nDownload it from https://github.com/MrurBo/school-modpack/releases")
    }

    private fun mismatchedPackwizKickText(): Text {
        return Text.literal("Your modpack hashes do not match the server.\nRestart your Minecraft instance, then reconnect.")
    }

    private fun registerServerNetworking() {
        val serverHashes = readPackwizHashes() ?: return

        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            val player = handler.player

            server.execute {
                if (!ServerPlayNetworking.canSend(player, channel)) {
                    player.networkHandler.disconnect(noPackwizFileKickText())
                    return@execute
                }

                pendingPlayers[player.uuid] = timeoutTicks
                ServerPlayNetworking.send(player, channel, PacketByteBufs.empty())
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(channel) { server, player, _, buf, _ ->
            val sentFile = buf.readBoolean()

            val clientHashes = if (sentFile) {
                Pair(buf.readString(256), buf.readString(256))
            } else {
                null
            }

            server.execute {
                pendingPlayers.remove(player.uuid)

                if (clientHashes == null) {
                    player.networkHandler.disconnect(noPackwizFileKickText())
                    return@execute
                }

                if (clientHashes.left != serverHashes.left || clientHashes.right != serverHashes.right) {
                    player.networkHandler.disconnect(mismatchedPackwizKickText())
                }
            }
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            pendingPlayers.entries.removeIf { entry ->
                val player = server.playerManager.getPlayer(entry.key) ?: return@removeIf true
                val remaining = entry.value - 1

                if (remaining <= 0) {
                    player.networkHandler.disconnect(noPackwizFileKickText())
                    true
                } else {
                    entry.setValue(remaining)
                    false
                }
            }
        }
    }
}