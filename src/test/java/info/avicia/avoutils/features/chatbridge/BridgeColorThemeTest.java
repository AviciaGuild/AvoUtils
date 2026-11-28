package info.avicia.avoutils.features.chatbridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgeColorThemeTest {

    @Test
    void defaultAquaMatchesClassicWynncraftGuildChatPalette() {
        BridgeColorTheme theme = BridgeColorTheme.of(BridgeColorTheme.DEFAULT_RGB);

        assertEquals(0x55FFFF, theme.rgb());
        assertEquals(0x55FFFF, theme.gutterColor().getValue());
        assertEquals(0x55FFFF, theme.pillBackground().getValue());
        assertEquals(0x000000, theme.pillForeground().getValue());
        assertEquals(0x00AAAA, theme.usernameColor().getValue());
        assertEquals(0x55FFFF, theme.messageColor().getValue());
    }

    @Test
    void brightCustomColorsUseBlackPillTextAndDarkerUsername() {
        BridgeColorTheme green = BridgeColorTheme.of(0x55FF55);
        assertEquals(0x000000, green.pillForeground().getValue());
        assertTrue(brightnessOf(green.usernameColor().getValue()) < brightnessOf(0x55FF55));

        BridgeColorTheme white = BridgeColorTheme.of(0xFFFFFF);
        assertEquals(0x000000, white.pillForeground().getValue());
        assertTrue(brightnessOf(white.usernameColor().getValue()) < brightnessOf(0xFFFFFF));
    }

    @Test
    void darkColorsFlipPillTextToWhiteAndLightenVeryDarkUsernames() {
        BridgeColorTheme darkBlue = BridgeColorTheme.of(0x0000AA);
        assertEquals(0xFFFFFF, darkBlue.pillForeground().getValue());

        BridgeColorTheme veryDark = BridgeColorTheme.of(0x181830);
        assertEquals(0xFFFFFF, veryDark.pillForeground().getValue());
        assertTrue(brightnessOf(veryDark.usernameColor().getValue()) > brightnessOf(0x181830));

        BridgeColorTheme black = BridgeColorTheme.of(0x000000);
        assertEquals(0xFFFFFF, black.pillForeground().getValue());
        assertNotEquals(0x000000, black.usernameColor().getValue());
    }

    @Test
    void masksUpperAlphaBits() {
        BridgeColorTheme theme = BridgeColorTheme.of(0xFF5865F2);
        assertEquals(0x5865F2, theme.rgb());
        assertEquals(0x5865F2, theme.messageColor().getValue());
        assertEquals(0xFFFFFF, theme.pillForeground().getValue());
    }

    private static int brightnessOf(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return Math.max(r, Math.max(g, b));
    }
}
