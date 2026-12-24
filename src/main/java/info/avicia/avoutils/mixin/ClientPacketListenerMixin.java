package info.avicia.avoutils.mixin;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.party.InGamePartyTracker;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.features.allies.AllyRaidsFeature;
import info.avicia.avoutils.features.chatbridge.ChatBridgeFeature;
import info.avicia.avoutils.features.guildstorage.GuildStorageFeature;
import info.avicia.avoutils.features.rewards.RewardsFeature;
import info.avicia.avoutils.features.wardetector.WarDetectorFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {

    @Inject(method = "handleSystemChat", at = @At("HEAD"), cancellable = true)
    private void avoutils$onGameMessage(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || !mc.isSameThread()) {
                return;
            }
            if (packet.overlay()) {
                return;
            }
            if (!WynncraftServerPolicy.isOnWynncraft()) {
                return;
            }
            AvoUtilsMod mod = AvoUtilsMod.getInstance();
            Component message = packet.content();
            if (mod == null || message == null) {
                return;
            }
            // Each on its own: a feature that fails doesn't keep the message from the others
            mod.withFeature(RewardsFeature.class, rewards -> rewards.onSystemChat(message));
            mod.withFeature(ChatBridgeFeature.class, bridge -> bridge.onSystemChat(message));
            mod.withFeature(GuildStorageFeature.class, storage -> storage.onSystemChat(message));
            mod.withFeature(WarDetectorFeature.class, war -> war.onSystemChat(message));
            mod.withFeature(AllyRaidsFeature.class, allyRaids -> allyRaids.onSystemChat(message));
            if (InGamePartyTracker.getInstance().onChatMessage(message)) {
                ci.cancel();
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] Error handling game message in mixin", e);
        }
    }
}
