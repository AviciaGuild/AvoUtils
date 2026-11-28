package info.avicia.avoutils.features.chatbridge;

import java.awt.Color;
import net.minecraft.network.chat.TextColor;

/**
 * Cohesive colour palette for a bridged Discord message derived from a single 24-bit RGB colour.
 *
 * At the default Aqua ({@code #55FFFF}), the gutter, pill background, and body match Wynncraft's
 * native guild chat colour while the username uses classic Dark Aqua ({@code #00AAAA}). For custom
 * colours, the username is shaded for contrast and the {@code AVO} pill label switches between
 * black and white based on perceived luminance.
 */
public record BridgeColorTheme(
        int rgb,
        TextColor gutterColor,
        TextColor pillBackground,
        TextColor pillForeground,
        TextColor usernameColor,
        TextColor messageColor) {

    public static final int DEFAULT_RGB = 0x55FFFF;
    private static final int DEFAULT_USERNAME_RGB = 0x00AAAA;
    private static final TextColor BLACK = TextColor.fromRgb(0x000000);
    private static final TextColor WHITE = TextColor.fromRgb(0xFFFFFF);

    public static BridgeColorTheme of(int rawRgb) {
        int rgb = rawRgb & 0xFFFFFF;
        TextColor base = TextColor.fromRgb(rgb);
        TextColor pillFg = contrastForeground(rgb);
        TextColor username = TextColor.fromRgb(deriveUsernameRgb(rgb));
        return new BridgeColorTheme(rgb, base, base, pillFg, username, base);
    }

    static TextColor contrastForeground(int rawRgb) {
        int rgb = rawRgb & 0xFFFFFF;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        double luminance = 0.299 * r + 0.587 * g + 0.114 * b;
        return luminance >= 128.0 ? BLACK : WHITE;
    }

    static int deriveUsernameRgb(int rawRgb) {
        int rgb = rawRgb & 0xFFFFFF;
        if (rgb == DEFAULT_RGB) {
            return DEFAULT_USERNAME_RGB;
        }
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        float[] hsb = Color.RGBtoHSB(r, g, b, null);
        if (hsb[2] >= 0.45f) {
            float sat = hsb[1] > 0.05f ? Math.min(1.0f, hsb[1] * 1.15f) : hsb[1];
            float bri = hsb[2] * 0.72f;
            return Color.HSBtoRGB(hsb[0], sat, bri) & 0xFFFFFF;
        }
        float bri = Math.min(1.0f, hsb[2] + 0.28f);
        return Color.HSBtoRGB(hsb[0], hsb[1], bri) & 0xFFFFFF;
    }
}
