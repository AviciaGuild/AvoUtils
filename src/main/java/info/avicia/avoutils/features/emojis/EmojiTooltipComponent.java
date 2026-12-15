package info.avicia.avoutils.features.emojis;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.CommonColors;
import org.joml.Matrix3x2fStack;

/**
 * Custom tooltip component rendering a large emoji preview and shortcode name.
 */
@Environment(EnvType.CLIENT)
public class EmojiTooltipComponent implements ClientTooltipComponent {

    private final String emojiChar;
    private final String emojiName;
    private final int size;

    public EmojiTooltipComponent(String emojiChar, String emojiName, int size) {
        this.emojiChar = emojiChar;
        this.emojiName = emojiName;
        this.size = size;
    }

    public EmojiTooltipComponent(String emojiChar, String emojiName) {
        this(emojiChar, emojiName, 32);
    }

    public String getEmojiChar() {
        return emojiChar;
    }

    public String getEmojiName() {
        return emojiName;
    }

    public int getSize() {
        return size;
    }

    @Override
    public int getWidth(Font textRenderer) {
        String label = emojiName != null ? ":" + emojiName + ":" : "";
        int textWidth = textRenderer.width(label);
        return Math.max(size, textWidth);
    }

    @Override
    public int getHeight(Font textRenderer) {
        return size + 7 + textRenderer.lineHeight;
    }

    public static float calculateScale(int size, float fontWidth, boolean isTwemoji) {
        float baseHeight = isTwemoji ? 9.0f : 8.0f;
        return Math.min((float) size / Math.max(1.0f, fontWidth), (float) size / baseHeight);
    }

    @Override
    public void extractImage(Font textRenderer, int x, int y, int width, int height, GuiGraphicsExtractor context) {
        if (emojiChar == null || emojiChar.isEmpty()) {
            return;
        }

        Component emojiComponent = Component.literal(emojiChar)
                .withStyle(Style.EMPTY.withFont(EmojiFeature.EMOJI_FONT));
        float emojiFontWidth = Math.max(1, textRenderer.width(emojiComponent));
        int codePoint = emojiChar.codePointAt(0);
        boolean isTwemoji = codePoint < EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT;
        float baseHeight = isTwemoji ? 9.0f : 8.0f;
        int localYOffset = isTwemoji ? 1 : 0;

        float scale = calculateScale(size, emojiFontWidth, isTwemoji);
        float drawnWidth = emojiFontWidth * scale;
        float drawnHeight = baseHeight * scale;

        float emojiX = x + (width - drawnWidth) / 2.0f;
        float emojiY = y + 2.0f + (size - drawnHeight) / 2.0f;

        Matrix3x2fStack matrices = context.pose();
        matrices.pushMatrix();
        try {
            matrices.translate(emojiX, emojiY);
            matrices.scale(scale, scale);
            context.text(textRenderer, emojiComponent, 0, localYOffset, CommonColors.WHITE, false);
        } finally {
            matrices.popMatrix();
        }

        String label = emojiName != null ? ":" + emojiName + ":" : "";
        int textWidth = textRenderer.width(label);
        int textX = x + Math.max(0, (width - textWidth) / 2);
        int textY = y + size + 5;
        context.text(textRenderer, label, textX, textY, 0xFFAAAAAA);
    }
}

