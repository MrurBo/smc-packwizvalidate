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
import org.MrurBo.smcPackwizvalidate.common.Common
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SmcPackwizvalidate : ModInitializer {
    private val logger = LoggerFactory.getLogger("smc-packwizvalidate")

    private val pendingPlayers: MutableMap<UUID, Int> = kotlin.collections.mutableMapOf<UUID, Int>()
    private val timeoutTicks = 200

    private val kicksNextTick: MutableMap<UUID, Text> = kotlin.collections.mutableMapOf<UUID, Text>()

    override fun onInitialize() {
        logger.info("Initializing smc-packwizvalidate")
        registerServerNetworking()
    }

    private fun noPackwizFileKickText(): Text {
        return Text.literal("This server requires the modpack.\nDownload it from https://github.com/MrurBo/school-modpack/releases")
    }

    private fun mismatchedPackwizKickText(): Text {
        return Text.literal("Your modpack hashes do not match the server.\nRestart your Minecraft instance, then reconnect.")
    }

    private fun registerServerNetworking() {
        val serverHashes = Common.readPackwizHashes() ?: return

        logger.info("Registering packwiz validation networking on channel {}", Common.channel)

        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            val player = handler.player

            server.execute {
                logger.info("Checking packwiz validation for {}", player.gameProfile.name)

                if (!ServerPlayNetworking.canSend(player, Common.channel)) {
                    logger.warn("{} cannot send on channel {}, disconnecting", player.gameProfile.name, Common.channel)
                    kicksNextTick[player.uuid] = noPackwizFileKickText()
                    return@execute
                }

                pendingPlayers[player.uuid] = timeoutTicks
                logger.info("Sending packwiz hash check to {}", player.gameProfile.name)
                ServerPlayNetworking.send(player, Common.channel, PacketByteBufs.empty())
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(Common.channel) { server, player, _, buf, _ ->
            val sentFile = buf.readBoolean()

            val clientHashes = if (sentFile) {
                Pair(buf.readString(256), buf.readString(256))
            } else {
                null
            }

            server.execute {
                pendingPlayers.remove(player.uuid)

                if (clientHashes == null) {
                    logger.warn("{} did not send packwiz hashes, disconnecting", player.gameProfile.name)
                    kicksNextTick[player.uuid] = noPackwizFileKickText()
                    return@execute
                }

                if (clientHashes.left != serverHashes.left || clientHashes.right != serverHashes.right) {
                    logger.warn("{} has mismatched packwiz hashes, disconnecting", player.gameProfile.name)
                    kicksNextTick[player.uuid] = mismatchedPackwizKickText()
                } else {
                    logger.info("{} passed packwiz validation", player.gameProfile.name)
                }
            }
        }

        ServerTickEvents.END_SERVER_TICK.register { server ->
            kicksNextTick.entries.removeIf { entry ->
                val player = server.playerManager.getPlayer(entry.key) ?: return@removeIf true
                player.networkHandler.disconnect(entry.value)
                true
            }

            pendingPlayers.entries.removeIf { entry ->
                val player = server.playerManager.getPlayer(entry.key) ?: return@removeIf true
                val remaining = entry.value - 1

                if (remaining <= 0) {
                    logger.warn("{} timed out during packwiz validation, disconnecting", player.gameProfile.name)
                    kicksNextTick[player.uuid] = noPackwizFileKickText()
                    true
                } else {
                    entry.setValue(remaining)
                    false
                }
            }
        }
    }
}