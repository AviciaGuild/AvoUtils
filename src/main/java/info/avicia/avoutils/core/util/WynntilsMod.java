package info.avicia.avoutils.core.util;

import net.fabricmc.loader.api.FabricLoader;

/** Wynntils, which some features use when it's installed. */
public final class WynntilsMod {

    private static final String MOD_ID = "wynntils";

    private WynntilsMod() {
    }

    public static boolean isLoaded() {
        try {
            return FabricLoader.getInstance() != null && FabricLoader.getInstance().isModLoaded(MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
