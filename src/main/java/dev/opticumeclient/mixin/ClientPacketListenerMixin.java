package dev.opticumeclient.mixin;

import dev.opticumeclient.client.autobuy.AutoBuyEngine;
import dev.opticumeclient.client.bots.BotContext;
import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.bots.IBotListener;
import dev.opticumeclient.client.command.CommandManager;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.BackTrackModule;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.modules.movement.BlinkModule;
import dev.opticumeclient.client.modules.movement.VelocityModule;
import dev.opticumeclient.client.modules.other.AntiCheatDetectModule;
import dev.opticumeclient.client.modules.other.AuctionHelperModule;
import dev.opticumeclient.client.modules.other.AutoAcceptModule;
import dev.opticumeclient.client.modules.other.AutoDisableModule;
import dev.opticumeclient.client.modules.other.FlagCheckModule;
import dev.opticumeclient.client.modules.other.NoRotateSetModule;
import dev.opticumeclient.client.modules.visuals.KillEffectModule;
import dev.opticumeclient.client.modules.visuals.PopChamsModule;
import dev.opticumeclient.client.modules.visuals.TotemEffectModule;
import dev.opticumeclient.client.script.ScriptManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Unique private double opticume$preTpX;
    @Unique private double opticume$preTpY;
    @Unique private double opticume$preTpZ;
    @Unique private boolean opticume$hasPreTp;

    @Redirect(
            method = "*",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;packetProcessor()Lnet/minecraft/network/PacketProcessor;")
    )
    private PacketProcessor opticume$botPacketProcessor(Minecraft instance) {
        BotSession session = ((Object) this instanceof IBotListener botListener)
                ? botListener.opticume$getBotSession()
                : null;
        return BotSession.resolvePacketProcessor(session, instance);
    }

    @Redirect(
            method = "handleConfigurationStart",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V")
    )
    private void opticume$botClearLevel(Minecraft minecraft, Screen screen) {
        if (!BotContext.isBackgroundContextActive()) {
            minecraft.clearClientLevel(screen);
            return;
        }
        ((ClientPacketListener) (Object) this).clearLevel();
        minecraft.level = null;
        minecraft.player = null;
        minecraft.gameMode = null;
    }

    @Inject(
            method = "setActionBarText",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$botActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) {
            if (BotContext.current() != null && packet != null && packet.text() != null) {
                BotContext.current().setActionBar(packet.text().getString());
            }
            ci.cancel();
            return;
        }
        BotSession session = ((Object) this instanceof IBotListener botListener)
                ? botListener.opticume$getBotSession()
                : null;
        if (session != null && BotSessionManager.getInstance().isBackground(session)) {
            return;
        }
        if (packet != null && AutoBuyEngine.INSTANCE.onReceivePacket(packet)) {
            ci.cancel();
        }
    }

    @Inject(
            method = {"setTitleText", "setSubtitleText", "setTitlesAnimation", "handleTitlesClear", "handleTabListCustomisation", "handleBossUpdate"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$botHudPackets(CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) {
            ci.cancel();
        }
    }

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void opticume$onSendChat(String content, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        CommandManager.getInstance().executeCommands(content, ci);
    }

    private static final ThreadLocal<Boolean> OPTICUME_BYPASS_CMD = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void opticume$onSendCommand(String command, CallbackInfo ci) {
        if (Boolean.TRUE.equals(OPTICUME_BYPASS_CMD.get()) || BotContext.isBackgroundContextActive()) return;
        AuctionHelperModule ah = AuctionHelperModule.getInstance();
        if (ah != null && ah.isEnabled()) {
            String rewritten = ah.rewriteOutgoingCommand(command);
            if (rewritten != null && !rewritten.equals(command)) {
                ci.cancel();
                OPTICUME_BYPASS_CMD.set(Boolean.TRUE);
                try {
                    ((ClientPacketListener) (Object) this).sendCommand(rewritten);
                } finally {
                    OPTICUME_BYPASS_CMD.set(Boolean.FALSE);
                }
            }
        }
    }

    @Inject(
            method = "handleSystemChat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$onSystemChat(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive() || packet == null) return;
        BotSession session = ((Object) this instanceof IBotListener botListener)
                ? botListener.opticume$getBotSession()
                : null;
        if (session != null && BotSessionManager.getInstance().isBackground(session)) {
            return;
        }
        if (AutoBuyEngine.INSTANCE.onReceivePacket(packet)) {
            ci.cancel();
            return;
        }
        if (packet.overlay()) return;
        AutoAcceptModule autoAccept = AutoAcceptModule.getInstance();
        if (autoAccept != null && autoAccept.isEnabled() && packet.content() != null) {
            autoAccept.onIncomingChat(packet.content().getString());
        }
        dev.opticumeclient.client.modules.visuals.ObjectInfoModule objInfo =
                dev.opticumeclient.client.modules.visuals.ObjectInfoModule.getInstance();
        if (objInfo != null && objInfo.isEnabled() && packet.content() != null) {
            objInfo.onChatMessage(packet.content().getString());
        }
    }

    @Inject(
            method = "handleDisguisedChat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$onAutoBuyDisguisedChat(ClientboundDisguisedChatPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive() || packet == null) return;
        BotSession session = ((Object) this instanceof IBotListener botListener)
                ? botListener.opticume$getBotSession()
                : null;
        if (session != null && BotSessionManager.getInstance().isBackground(session)) {
            return;
        }
        if (AutoBuyEngine.INSTANCE.onReceivePacket(packet)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "handlePlayerChat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$onAutoBuyPlayerChat(ClientboundPlayerChatPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive() || packet == null) return;
        BotSession session = ((Object) this instanceof IBotListener botListener)
                ? botListener.opticume$getBotSession()
                : null;
        if (session != null && BotSessionManager.getInstance().isBackground(session)) {
            return;
        }
        if (AutoBuyEngine.INSTANCE.onReceivePacket(packet)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "handleEntityEvent",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundEntityEventPacket;getEntity(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;")
    )
    private void opticume$onEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.level == null) return;

        byte eventId = packet.getEventId();
        Entity entity = packet.getEntity(mc.level);
        if (entity == null) return;

        // 1. Totem Pop (35)
        if (eventId == 35) {
            ScriptManager.getInstance().onTotemPop(entity);
            PopChamsModule pop = ModuleManager.getInstance().getModule(PopChamsModule.class);
            if (pop != null && pop.isEnabled()) {
                pop.onTotemPop(entity);
            }
            TotemEffectModule totemFx = TotemEffectModule.getInstance();
            if (totemFx != null && totemFx.isEnabled()) {
                totemFx.onTotemPop(entity);
            }
        }

        // 2. Entity Death (3)
        if (eventId == 3) {
            ScriptManager.getInstance().onEntityDeath(entity);
            KillEffectModule kill = ModuleManager.getInstance().getModule(KillEffectModule.class);
            if (kill != null && kill.isEnabled()) {
                kill.onEntityDeath(entity);
            }
        }
    }

    @Inject(
            method = "handleDamageEvent",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER)
    )
    private void opticume$onDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive() || packet == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return;

        ScriptManager sm = ScriptManager.getInstance();
        if (packet.sourceCauseId() == mc.player.getId()) {
            Entity victim = mc.level.getEntity(packet.entityId());
            if (victim != null && victim != mc.player) {
                sm.recordAttack(victim);
            }
        }
        if (packet.entityId() == mc.player.getId()) {
            String source = "generic";
            if (packet.sourceType() != null) {
                if (packet.sourceType().isBound()) {
                    source = packet.sourceType().value().msgId();
                } else {
                    source = packet.sourceType().getRegisteredNameIfPresent().orElse("generic");
                }
            }
            Entity attacker = packet.sourceCauseId() > 0 ? mc.level.getEntity(packet.sourceCauseId()) : null;
            String attackerName = attacker != null && attacker.getName() != null ? attacker.getName().getString() : "";
            sm.onHurt(source, attackerName);
            FakeLagModule fakeLag = FakeLagModule.getInstance();
            if (fakeLag != null && fakeLag.isEnabled()) {
                fakeLag.onHurt();
            }
        }
    }

    @Inject(
            method = "handleMovePlayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER)
    )
    private void opticume$beforeHandleMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            NoRotateSetModule nrs = NoRotateSetModule.getInstance();
            if (nrs != null && nrs.isEnabled()) {
                nrs.beforeServerMovePlayer(mc.player);
            }
            this.opticume$preTpX = mc.player.getX();
            this.opticume$preTpY = mc.player.getY();
            this.opticume$preTpZ = mc.player.getZ();
            this.opticume$hasPreTp = true;
        } else {
            this.opticume$hasPreTp = false;
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void opticume$afterHandleMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            NoRotateSetModule nrs = NoRotateSetModule.getInstance();
            if (nrs != null && nrs.isEnabled()) {
                nrs.afterServerMovePlayer(mc.player);
            }
            if (this.opticume$hasPreTp) {
                this.opticume$hasPreTp = false;
                FlagCheckModule fc = FlagCheckModule.getInstance();
                if (fc != null) {
                    fc.onSetbackPacket(this.opticume$preTpX, this.opticume$preTpY, this.opticume$preTpZ);
                }
            }
            FakeLagModule fl = FakeLagModule.getInstance();
            if (fl != null && fl.isEnabled()) {
                fl.onServerTeleport();
            }
            BlinkModule blink = BlinkModule.getInstance();
            if (blink != null && blink.isEnabled()) {
                blink.onServerTeleport();
            }
            BackTrackModule bt = BackTrackModule.getInstance();
            if (bt != null && bt.isEnabled()) {
                bt.onSelfTeleport();
            }
            if (packet != null) {
                AutoBuyEngine.INSTANCE.onReceivePacket(packet);
            }
        }
    }

    @Inject(
            method = "handleEntityPositionSync",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$onBackTrackPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        BackTrackModule bt = BackTrackModule.getInstance();
        if (bt != null && bt.onReceivePacket(packet, (PacketListener) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "handleMoveEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER),
            cancellable = true
    )
    private void opticume$onBackTrackMoveEntity(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        BackTrackModule bt = BackTrackModule.getInstance();
        if (bt != null && bt.onReceivePacket(packet, (PacketListener) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "handleLogin",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER)
    )
    private void opticume$onHandleLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        FlagCheckModule fc = FlagCheckModule.getInstance();
        if (fc != null) fc.onWorldReset();
        AntiCheatDetectModule ac = AntiCheatDetectModule.getInstance();
        if (ac != null) ac.onServerReset();
    }

    @Inject(
            method = "handleRespawn",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER)
    )
    private void opticume$onHandleRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        FlagCheckModule fc = FlagCheckModule.getInstance();
        if (fc != null) fc.onWorldReset();
        AutoDisableModule.onWorldChange();
        if (packet != null) {
            AutoBuyEngine.INSTANCE.onReceivePacket(packet);
        }
    }

    @Inject(
            method = "handleSetEntityMotion",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"),
            cancellable = true
    )
    private void opticume$onEntityMotion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || packet.id() != mc.player.getId()) return;

        VelocityModule vel = ModuleManager.getInstance().getModule(VelocityModule.class);
        if (vel == null || !vel.isEnabled()) return;

        if (vel.isCancelMode()) {
            ci.cancel();
            return;
        }
        if (vel.isGrimSkipMode()) {
            if (mc.player.tickCount % 2 == 0) {
                ci.cancel();
            }
            return;
        }

        double h = vel.getHorizontalFactor();
        double v = vel.getVerticalFactor();
        if (h == 0.0 && v == 0.0) {
            ci.cancel();
            return;
        }
        if (h != 1.0 || v != 1.0) {
            Vec3 m = packet.movement();
            mc.player.lerpMotion(new Vec3(m.x * h, m.y * v, m.z * h));
            ci.cancel();
        }
    }

    @Inject(
            method = "handleExplosion",
            at = @At(value = "INVOKE", target = "Ljava/util/Optional;ifPresent(Ljava/util/function/Consumer;)V"),
            cancellable = true
    )
    private void opticume$onExplosionKnockback(ClientboundExplodePacket packet, CallbackInfo ci) {
        if (BotContext.isBackgroundContextActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        VelocityModule vel = ModuleManager.getInstance().getModule(VelocityModule.class);
        if (vel == null || !vel.isEnabled() || !vel.isExplosions()) return;

        if (vel.isCancelMode() || (vel.isGrimSkipMode() && mc.player.tickCount % 2 == 0)) {
            ci.cancel();
            return;
        }

        double h = vel.getHorizontalFactor();
        double v = vel.getVerticalFactor();
        if (h == 0.0 && v == 0.0) {
            ci.cancel();
            return;
        }
        if (h != 1.0 || v != 1.0) {
            packet.playerKnockback().ifPresent(kb ->
                    mc.player.pushFromExplosion(new Vec3(kb.x * h, kb.y * v, kb.z * h)));
            ci.cancel();
        }
    }
}
