package info.avicia.avoutils.mixin;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.features.allies.AllySnapshotFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows {@link AllySnapshotFeature} the menus the server opens and their items.
 * <p>
 * These only read the packets. The priority is below the default so that they run before Wynntils' handlers of the
 * same packets (handlers at the same point run in the order of their mixins' priorities): Wynntils reads the
 * guild's menus by itself when a character is loaded, and cancels those packets so no screen opens. Seeing them
 * first, the allied guilds are read then too, without anyone opening the menu.
 */
@Mixin(value = ClientPacketListener.class, priority = 900)
public class MenuPacketMixin {

    @Inject(method = "handleOpenScreen", at = @At("HEAD"))
    private void avoutils$onOpenScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        try {
            AllySnapshotFeature allies = avoutils$allies();
            if (allies != null) {
                allies.onMenuOpened(packet.getContainerId(), packet.getTitle().getString());
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [Allies] Error handling an opened menu", e);
        }
    }

    @Inject(method = "handleContainerContent", at = @At("HEAD"))
    private void avoutils$onContainerContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        try {
            AllySnapshotFeature allies = avoutils$allies();
            if (allies != null) {
                allies.onMenuItems(packet.containerId(), packet.items());
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [Allies] Error handling a menu's items", e);
        }
    }

    /** The feature, on the game's thread only: each packet first gets here on the network thread. */
    private static AllySnapshotFeature avoutils$allies() {
        Minecraft mc = Minecraft.getInstance();
        AvoUtilsMod mod = AvoUtilsMod.getInstance();
        return mc != null && mc.isSameThread() && mod != null ? mod.getFeature(AllySnapshotFeature.class) : null;
    }
}
