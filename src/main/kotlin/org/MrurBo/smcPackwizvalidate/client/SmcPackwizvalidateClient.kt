package org.MrurBo.smcPackwizvalidate.client

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import org.MrurBo.smcPackwizvalidate.SmcPackwizvalidate

object SmcPackwizvalidateClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(SmcPackwizvalidate.channel) { client, _, handler, _ ->
            client.execute {
                val hashes = SmcPackwizvalidate.readPackwizHashes()
                val buf = PacketByteBufs.create()

                buf.writeBoolean(hashes != null)

                if (hashes != null) {
                    buf.writeString(hashes.left)
                    buf.writeString(hashes.right)
                }

                ClientPlayNetworking.send(SmcPackwizvalidate.channel, buf)
            }
        }
    }
}