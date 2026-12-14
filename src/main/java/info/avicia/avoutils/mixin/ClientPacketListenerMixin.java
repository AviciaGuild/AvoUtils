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
            avoutils$notifyRewards(packet);
            if (packet.content() != null && AvoUtilsMod.getInstance() != null) {
                if (InGamePartyTracker.getInstance().onChatMessage(packet.content())) {
                    ci.cancel();
                }
                ChatBridgeFeature cb = AvoUtilsMod.getInstance().getFeature(ChatBridgeFeature.class);
                if (cb != null) {
                    cb.onSystemChat(packet.content());
                }
                GuildStorageFeature storage = AvoUtilsMod.getInstance().getFeature(GuildStorageFeature.class);
                if (storage != null) {
                    storage.onSystemChat(packet.content());
                }
                WarDetectorFeature war = AvoUtilsMod.getInstance().getFeature(WarDetectorFeature.class);
                if (war != null) {
                    war.onSystemChat(packet.content());
                }
                AllyRaidsFeature allyRaids = AvoUtilsMod.getInstance().getFeature(AllyRaidsFeature.class);
                if (allyRaids != null) {
                    allyRaids.onSystemChat(packet.content());
                }
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] Error handling game message in mixin", e);
        }
    }

    private static void avoutils$notifyRewards(ClientboundSystemChatPacket packet) {
        try {
            AvoUtilsMod mod = AvoUtilsMod.getInstance();
            RewardsFeature rewards = mod != null ? mod.getFeature(RewardsFeature.class) : null;
            if (rewards != null && packet.content() != null) {
                rewards.onSystemChat(packet.content());
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [Rewards] Error handling game message", e);
        }
    }
}
