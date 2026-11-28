package info.avicia.avoutils.core.config;

import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * A 24-bit RGB colour setting stored as an uppercase {@code #RRGGBB} hex string in {@link ModConfig}.
 */
public record ColorSetting(
        ConfigSection section,
        String label,
        Function<ModConfig, String> getter,
        BiConsumer<ModConfig, String> setter,
        ToggleSetting parent) implements Setting {

    public static final int DEFAULT_FALLBACK_RGB = 0x55FFFF;

    public static ColorSetting of(ConfigSection section, String label,
                                  Function<ModConfig, String> getter, BiConsumer<ModConfig, String> setter) {
        return new ColorSetting(section, label, getter, setter, null);
    }

    /** Only editable while {@code parent} is on. */
    public ColorSetting requires(ToggleSetting parent) {
        return new ColorSetting(section, label, getter, setter, parent);
    }

    /** Normalized {@code #RRGGBB} hex value, or the default if the stored value is invalid. */
    public String getHex(ModConfig config) {
        String normalized = config != null ? normalizeHex(getter.apply(config)) : null;
        return normalized != null ? normalized : defaultHex();
    }

    /** Stored 24-bit RGB value, or the default if {@code config} is null or invalid. */
    public int getRgb(ModConfig config) {
        if (config == null) {
            return defaultRgb();
        }
        return parseRgb(getter.apply(config), defaultRgb());
    }

    /** Stores a hex string if valid (normalizing to {@code #RRGGBB}); ignores invalid input. */
    public void setHex(ModConfig config, String rawHex) {
        String normalized = normalizeHex(rawHex);
        if (normalized != null) {
            setter.accept(config, normalized);
        }
    }

    /** Stores a 24-bit RGB int formatted as {@code #RRGGBB}. */
    public void setRgb(ModConfig config, int rgb) {
        setter.accept(config, formatHex(rgb));
    }

    /** The {@link ModConfig} field's initial value normalized as {@code #RRGGBB}. */
    public String defaultHex() {
        String normalized = normalizeHex(getter.apply(new ModConfig()));
        return normalized != null ? normalized : formatHex(DEFAULT_FALLBACK_RGB);
    }

    /** The {@link ModConfig} field's initial 24-bit RGB value. */
    public int defaultRgb() {
        return parseRgb(defaultHex(), DEFAULT_FALLBACK_RGB);
    }

    @Override
    public void validate(ModConfig config) {
        String normalized = normalizeHex(getter.apply(config));
        setter.accept(config, normalized != null ? normalized : defaultHex());
    }

    /**
     * Validates and normalizes a 6-digit hex colour string (with or without a leading {@code #})
     * into uppercase {@code #RRGGBB}, or returns {@code null} if invalid.
     */
    public static String normalizeHex(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.length() != 6) {
            return null;
        }
        for (int i = 0; i < 6; i++) {
            if (Character.digit(trimmed.charAt(i), 16) < 0) {
                return null;
            }
        }
        return "#" + trimmed.toUpperCase(Locale.ROOT);
    }

    public static boolean isValidHex(String raw) {
        return normalizeHex(raw) != null;
    }

    public static int parseRgb(String raw, int fallbackRgb) {
        String normalized = normalizeHex(raw);
        if (normalized == null) {
            return fallbackRgb & 0xFFFFFF;
        }
        return Integer.parseInt(normalized.substring(1), 16);
    }

    public static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }
}
