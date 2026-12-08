package dev.opticumeclient.mixin;

import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.bots.IBotConnection;
import dev.opticumeclient.client.bots.IBotListener;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerMixin implements IBotListener {
    @Shadow @Final protected Minecraft minecraft;
    @Shadow @Final protected Connection connection;
    @Shadow protected String serverBrand;

    @Override
    public BotSession opticume$getBotSession() {
        return ((IBotConnection) (Object) this.connection).opticume$getBotSession();
    }

    @Redirect(
            method = "*",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;packetProcessor()Lnet/minecraft/network/PacketProcessor;")
    )
    private PacketProcessor opticume$botPacketProcessor(Minecraft instance) {
        BotSession session = opticume$getBotSession();
        return BotSession.resolvePacketProcessor(session, instance);
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void opticume$botOnDisconnect(DisconnectionDetails details, CallbackInfo ci) {
        BotSession session = opticume$getBotSession();
        if (session == null) return;

        BotSessionManager manager = BotSessionManager.getInstance();
        if (session == manager.getMainSession()) {
            if (manager.isForeground(session)) return;
            ci.cancel();
            ClientCommonPacketListenerImpl self = (ClientCommonPacketListenerImpl) (Object) this;
            this.minecraft.execute(() -> {
                manager.switchToMain();
                self.onDisconnect(details);
            });
            return;
        }
        if (details != null && details.reason() != null) {
            session.setDisconnectReason(details.reason().getString());
        }
        this.minecraft.execute(() -> manager.handleBotDisconnect(session));
        ci.cancel();
    }

    @Inject(
            method = "handleResourcePackPush",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$botResourcePack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        BotSession session = opticume$getBotSession();
        boolean isMain = (session == null || session == BotSessionManager.getInstance().getMainSession());
        if (isMain) {
            dev.opticumeclient.client.modules.other.ServerRPSpoofModule spoof =
                    dev.opticumeclient.client.modules.other.ServerRPSpoofModule.getInstance();
            if (spoof == null || !spoof.isEnabled()) {
                return;
            }
            this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
            this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DOWNLOADED));
            this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
            spoof.onSpoofedPack(packet.url());
            ci.cancel();
            return;
        }
        this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DOWNLOADED));
        this.connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        ci.cancel();
    }

    @Inject(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V", at = @At("RETURN"))
    private void opticume$onCustomPayload(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        BotSession session = opticume$getBotSession();
        if (session == null || session == BotSessionManager.getInstance().getMainSession()) {
            if (this.serverBrand != null && !this.serverBrand.isBlank()) {
                dev.opticumeclient.client.modules.other.AntiCheatDetectModule ac =
                        dev.opticumeclient.client.modules.other.AntiCheatDetectModule.getInstance();
                if (ac != null) {
                    ac.onBrandReceived(this.serverBrand);
                }
            }
        }
    }
}
