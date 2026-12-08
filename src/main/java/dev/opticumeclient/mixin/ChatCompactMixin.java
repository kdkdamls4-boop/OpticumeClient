package dev.opticumeclient.mixin;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.PriceParser;
import dev.opticumeclient.client.modules.other.NameProtectModule;
import dev.opticumeclient.client.modules.visuals.BetterChatModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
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
        // Strip leading [HH:mm:ss] timestamp so identical server lines stack even when timestamps differ
        if (clean.length() > 11 && clean.charAt(0) == '[' && clean.charAt(9) == ']') {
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
