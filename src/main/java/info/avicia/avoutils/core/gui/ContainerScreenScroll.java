package info.avicia.avoutils.core.gui;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.features.allies.AllyRaidsFeature;
import info.avicia.avoutils.features.rewards.RewardsFeature;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Brings the scroll wheel over a container screen to the side panels drawn by AbstractContainerScreenMixin.
 *
 * <p>The container screen no longer declares {@code mouseScrolled} for a mixin to inject into, so the wheel is
 * taken from Fabric's screen events instead. Those are per screen and reset whenever the screen is initialised or
 * resized, which is why the listener is added in {@code AFTER_INIT}.
 */
public final class ContainerScreenScroll {

    private ContainerScreenScroll() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof AbstractContainerScreen<?> container) {
                ScreenMouseEvents.allowMouseScroll(screen).register(
                        (ignored, mouseX, mouseY, horizontalAmount, verticalAmount) ->
                                !scrolledPanel(container, mouseX, mouseY, verticalAmount));
            }
        });
    }

    /** True if a panel used the scroll, which then doesn't reach the screen. */
    private static boolean scrolledPanel(AbstractContainerScreen<?> screen, double mouseX, double mouseY,
                                         double verticalAmount) {
        AvoUtilsMod mod = AvoUtilsMod.getInstance();
        if (mod == null || !WynncraftServerPolicy.isOnWynncraft()) {
            return false;
        }
        try {
            RewardsFeature rewards = mod.getFeature(RewardsFeature.class);
            if (rewards != null && rewards.onMouseScrolled(screen, mouseX, mouseY, verticalAmount)) {
                return true;
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [Rewards] Error in scroll hook", e);
        }
        try {
            AllyRaidsFeature allyRaids = mod.getFeature(AllyRaidsFeature.class);
            if (allyRaids != null && allyRaids.onMouseScrolled(screen, mouseX, mouseY, verticalAmount)) {
                return true;
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [Allies] Error in scroll hook", e);
        }
        return false;
    }
}
