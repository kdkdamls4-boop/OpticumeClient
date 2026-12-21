package dev.opticumeclient.mixin;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.PriceParser;
import dev.opticumeclient.client.modules.other.NameProtectModule;
import dev.opticumeclient.client.modules.visuals.BetterChatModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Environment(EnvType.CLIENT)
@Mixin(ChatComponent.class)
public abstract class ChatCompactMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow protected abstract void refreshTrimmedMessages();

    @Unique private Component opticume$lastOriginalText = null;
    @Unique private String opticume$lastCleanString = null;
    @Unique private int opticume$lastMessageCount = 1;
    @Unique private long opticume$lastNewMsgNs = 0L;
    @Unique private boolean opticume$chatSlidePushed = false;
    @Unique private GuiGraphicsExtractor opticume$chatSlideGraphics = null;

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component opticume$protectChatName(Component message) {
        Component out = message;
        if (out != null && NameProtectModule.shouldMaskChat()) {
            out = NameProtectModule.protectComponent(out);
        }
        BetterChatModule bc = BetterChatModule.getInstance();
        if (out != null && bc != null && bc.isEnabled()) {
            out = bc.decorateIncoming(out);
        }
        return out;
    }

    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void opticume$compactAutoBuyChat(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        if (message == null) return;
        this.opticume$lastNewMsgNs = System.nanoTime();

        BetterChatModule bc = BetterChatModule.getInstance();
        boolean betterChatStack = bc != null && bc.isEnabled() && bc.shouldStackDuplicates();
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        boolean compactAutoBuy = cfg == null || cfg.compactChat;
        if (!betterChatStack && !compactAutoBuy) {
            this.opticume$lastCleanString = null;
            this.opticume$lastOriginalText = null;
            this.opticume$lastMessageCount = 1;
            return;
        }

        String raw = message.getString();
        if (raw == null || raw.isBlank()) return;

        String clean = PriceParser.stripFormatting(raw).trim();
        // Skip leading [HH:mm:ss] timestamp strictly so 8-char player/channel tags are never merged
        if (clean.length() > 10 && clean.charAt(0) == '[' && clean.charAt(9) == ']'
                && clean.charAt(3) == ':' && clean.charAt(6) == ':'
                && Character.isDigit(clean.charAt(1)) && Character.isDigit(clean.charAt(2))
                && Character.isDigit(clean.charAt(4)) && Character.isDigit(clean.charAt(5))
                && Character.isDigit(clean.charAt(7)) && Character.isDigit(clean.charAt(8))) {
            clean = clean.substring(10).trim();
        }
        if (clean.isEmpty()) return;

        if (clean.equals(this.opticume$lastCleanString) && !this.allMessages.isEmpty() && this.opticume$lastOriginalText != null) {
            this.opticume$lastMessageCount++;
            Component stacked = this.opticume$lastOriginalText.copy()
                    .append(Component.literal(" §7(x" + this.opticume$lastMessageCount + ")"));

            GuiMessage previousLine = this.allMessages.get(0);
            this.allMessages.set(0, new GuiMessage(previousLine.addedTime(), stacked, previousLine.signature(), previousLine.source(), previousLine.tag()));

            int scroll = this.chatScrollbarPos;
            this.refreshTrimmedMessages();
            if (scroll > 0) {
                this.chatScrollbarPos = scroll;
            }
            ci.cancel();
            return;
        }

        this.opticume$lastCleanString = clean;
        this.opticume$lastOriginalText = message.copy();
        this.opticume$lastMessageCount = 1;
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void opticume$slideNewMessages(GuiGraphicsExtractor graphics, Font font, int currentTick,
                                           int mouseX, int mouseY, ChatComponent.DisplayMode displayMode,
                                           boolean insertionClickMode, CallbackInfo ci) {
        if (this.opticume$chatSlidePushed) {
            if (graphics == this.opticume$chatSlideGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$chatSlidePushed = false;
            this.opticume$chatSlideGraphics = null;
        }
        if (this.chatScrollbarPos == 0 && this.opticume$lastNewMsgNs > 0L && graphics != null) {
            float elapsed = (System.nanoTime() - this.opticume$lastNewMsgNs) * 1.0e-9f;
            if (elapsed >= 0.0f && elapsed < 0.24f) {
                float t = Math.min(1.0f, elapsed / 0.24f);
                float inv = 1.0f - t;
                float ease = 1.0f - inv * inv * inv;
                graphics.pose().pushMatrix();
                graphics.pose().translate(0.0f, (1.0f - ease) * 7.0f);
                this.opticume$chatSlidePushed = true;
                this.opticume$chatSlideGraphics = graphics;
            }
        }
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void opticume$slideNewMessagesEnd(GuiGraphicsExtractor graphics, Font font, int currentTick,
                                              int mouseX, int mouseY, ChatComponent.DisplayMode displayMode,
                                              boolean insertionClickMode, CallbackInfo ci) {
        if (this.opticume$chatSlidePushed) {
            if (graphics != null && graphics == this.opticume$chatSlideGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$chatSlidePushed = false;
            this.opticume$chatSlideGraphics = null;
        }
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at = @At("RETURN")
    )
    private void opticume$slideNewMessagesCleanup(GuiGraphicsExtractor graphics, Font font, int currentTick,
                                                  int mouseX, int mouseY, ChatComponent.DisplayMode displayMode,
                                                  boolean insertionClickMode, CallbackInfo ci) {
        if (this.opticume$chatSlidePushed) {
            if (graphics != null && graphics == this.opticume$chatSlideGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$chatSlidePushed = false;
            this.opticume$chatSlideGraphics = null;
        }
    }

    @Inject(method = "clearMessages", at = @At("HEAD"), cancellable = true)
    private void opticume$resetCompactAutoBuyChat(boolean clearHistory, CallbackInfo ci) {
        BetterChatModule bc = BetterChatModule.getInstance();
        if (bc != null && bc.shouldKeepHistoryOnClear(clearHistory)) {
            ci.cancel();
            return;
        }
        this.opticume$lastCleanString = null;
        this.opticume$lastOriginalText = null;
        this.opticume$lastMessageCount = 1;
    }

    @ModifyConstant(method = {"addMessageToQueue", "addMessageToDisplayQueue"}, constant = @Constant(intValue = 100))
    private int opticume$expandChatHistoryLimit(int vanillaLimit) {
        BetterChatModule bc = BetterChatModule.getInstance();
        return bc != null ? bc.getMaxHistoryLimit() : vanillaLimit;
    }
}
