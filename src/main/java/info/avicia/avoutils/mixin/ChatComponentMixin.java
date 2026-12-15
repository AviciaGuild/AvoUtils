package info.avicia.avoutils.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.features.chatbridge.ChatBridgeLineTracker;
import info.avicia.avoutils.features.chatbridge.ChatBridgeLineWrapping;
import info.avicia.avoutils.features.emojis.EmojiFeature;
import info.avicia.avoutils.features.emojis.EmojiReplacer;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts chat messages to track bridged Discord lines (for shield vs. rail grouping and
 * wrapped-line continuation indentation) and replace :shortcode: patterns with PUA emoji glyphs.
 */
@Mixin(ChatComponent.class)
public class ChatComponentMixin {

    @Inject(method = "clearMessages", at = @At("HEAD"))
    private void avoutils$onClearMessages(boolean clearSentMessages, CallbackInfo ci) {
        ChatBridgeLineTracker.reset();
    }

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Component avoutils$replaceEmojis(Component message) {
        if (message == null) {
            return null;
        }
        ChatBridgeLineTracker.onChatMessageAdded(message);

        if (!WynncraftServerPolicy.isOnWynncraft()) {
            return message;
        }
        AvoUtilsMod mod = AvoUtilsMod.getInstance();
        if (mod == null) {
            return message;
        }
        EmojiFeature feature = mod.getFeature(EmojiFeature.class);
        if (feature == null || !feature.isEnabled()) {
            return message;
        }
        try {
            Component replaced = EmojiReplacer.replace(message);
            ChatBridgeLineTracker.retain(message, replaced);
            return replaced;
        } catch (Exception e) {
            return message;
        }
    }

    @WrapOperation(
            method = "addMessageToDisplayQueue",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"
            )
    )
    private List<FormattedCharSequence> avoutils$wrapBridgeContinuations(
            GuiMessage message, Font font, int maxWidth, Operation<List<FormattedCharSequence>> original) {
        List<FormattedCharSequence> initialLines = original.call(message, font, maxWidth);
        Component continuationPrefix = ChatBridgeLineTracker.continuationPrefixFor(message.content());
        if (continuationPrefix == null) {
            return initialLines;
        }
        return ChatBridgeLineWrapping.wrapBridgeMessage(
                initialLines,
                maxWidth,
                font.width(continuationPrefix),
                width -> original.call(message, font, width),
                continuationPrefix);
    }
}
