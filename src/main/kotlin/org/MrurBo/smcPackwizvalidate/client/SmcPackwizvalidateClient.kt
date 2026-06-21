package org.MrurBo.smcPackwizvalidate.client

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import org.MrurBo.smcPackwizvalidate.SmcPackwizvalidate
import org.MrurBo.smcPackwizvalidate.common.Common
import org.slf4j.LoggerFactory

object SmcPackwizvalidateClient : ClientModInitializer {
    private val logger = LoggerFactory.getLogger("smc-packwizvalidate-client")

    override fun onInitializeClient() {
        logger.info("Initializing smc-packwizvalidate client")

        ClientPlayNetworking.registerGlobalReceiver(Common.channel) { client, _, handler, _ ->
            logger.info("Received packwiz hash check request from server")

            client.execute {
                val hashes = Common.readPackwizHashes()
                val buf = PacketByteBufs.create()

                buf.writeBoolean(hashes != null)

                if (hashes != null) {
                    logger.info("Sending packwiz hashes to server")
                    buf.writeString(hashes.left)
                    buf.writeString(hashes.right)
                } else {
                    logger.warn("packwiz.json was not found or could not be read; telling server hashes are missing")
                }

                ClientPlayNetworking.send(Common.channel, buf)
            }
        }
    }
}