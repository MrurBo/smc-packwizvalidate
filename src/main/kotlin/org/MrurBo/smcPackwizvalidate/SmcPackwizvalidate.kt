package org.MrurBo.smcPackwizvalidate

import com.google.gson.JsonParser
import io.netty.buffer.Unpooled
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.PacketByteBuf
import net.minecraft.text.Text
import net.minecraft.util.Identifier
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object SmcPackwizvalidate : ModInitializer, ClientModInitializer {
    private val channel = Identifier("smc", "packwiz_hash_check")
    private val pendingPlayers = ConcurrentHashMap<UUID, Int>()
    private const val timeoutTicks = 200

    override fun onInitialize() {
        registerServerNetworking()
    }

    override fun onInitializeClient() {
        registerClientNetworking()
    }

    private fun readPackwizHashes(): Pair<String, String>? {
        val path = FabricLoader.getInstance().gameDir.resolve("packwiz.json")
        if (!Files.exists(path)) return null

        return runCatching {
            Files.newBufferedReader(path).use { reader ->
                val json = JsonParser.parseReader(reader).asJsonObject
                val packFileHash = json.getAsJsonObject("packFileHash").get("value").asString
                val indexFileHash = json.getAsJsonObject("indexFileHash").get("value").asString
                packFileHash to indexFileHash
            }
        }.getOrNull()
    }

    private fun noPackwizFileKickText(): Text {
        return Text.literal("This server requires the school modpack.\nDownload it from https://github.com/MrurBo/school-modpack/releases")
    }

    private fun mismatchedPackwizKickText(): Text {
        return Text.literal("Your school modpack hashes do not match the server.\nRestart your Minecraft instance, then reconnect.")
    }

    private fun registerClientNetworking() {
        ClientPlayNetworking.registerGlobalReceiver(channel) { client, _, _, _ ->
            client.execute {
                val hashes = readPackwizHashes()
                val buf = PacketByteBuf(Unpooled.buffer())

                buf.writeBoolean(hashes != null)

                if (hashes != null) {
                    buf.writeString(hashes.first)
                    buf.writeString(hashes.second)
                }

                ClientPlayNetworking.send(channel, buf)
            }
        }
    }

    private fun registerServerNetworking() {
        val serverHashes = readPackwizHashes() ?: error("Missing or invalid server packwiz.json")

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
            val sentFile = runCatching { buf.readBoolean() }.getOrDefault(false)

            val clientHashes = if (sentFile) {
                runCatching {
                    buf.readString(256) to buf.readString(256)
                }.getOrNull()
            } else {
                null
            }

            server.execute {
                pendingPlayers.remove(player.uuid)

                if (clientHashes == null) {
                    player.networkHandler.disconnect(noPackwizFileKickText())
                    return@execute
                }

                if (clientHashes.first != serverHashes.first || clientHashes.second != serverHashes.second) {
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