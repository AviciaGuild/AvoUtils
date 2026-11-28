package info.avicia.avoutils.core.gui;

import info.avicia.avoutils.core.config.ColorSetting;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Compact inline colour control for a {@link ColorSetting} row on the config screen:
 * a standardized {@link FlatTextFieldWidget} for {@code #RRGGBB} hex input, a clickable colour
 * swatch that opens the colour picker modal, and a reset-to-default icon button.
 */
public class FlatColorWidget extends AbstractWidget {

    public static final int WIDTH = 102;
    public static final int HEIGHT = 14;

    static final int HEX_WIDTH = 56;
    static final int GAP = 4;
    static final int SWATCH_WIDTH = 22;
    static final int RESET_WIDTH = 16;

    private int rgb;
    private final int defaultRgb;
    private final IntConsumer onColorChanged;
    private final Runnable onOpenPicker;
    private final FlatTextFieldWidget hexField;

    public FlatColorWidget(
            Font font,
            int x,
            int y,
            int initialRgb,
            int defaultRgb,
            IntConsumer onColorChanged,
            Runnable onOpenPicker) {
        super(x, y, WIDTH, HEIGHT, Component.empty());
        this.rgb = initialRgb & 0xFFFFFF;
        this.defaultRgb = defaultRgb & 0xFFFFFF;
        this.onColorChanged = onColorChanged;
        this.onOpenPicker = onOpenPicker;
        this.hexField = createHexField(
                font, x, y, HEX_WIDTH, HEIGHT, this.rgb,
                this::applyRgbFromField,
                this::finishEditing,
                this::cancelEditing);
    }

    /**
     * Builds a standardized {@code #RRGGBB} hex {@link FlatTextFieldWidget} shared by inline
     * config rows and the colour picker modal.
     */
    public static FlatTextFieldWidget createHexField(
            Font font,
            int x,
            int y,
            int width,
            int height,
            int initialRgb,
            IntConsumer onValidRgb,
            Runnable onConfirm,
            Runnable onCancel) {
        FlatTextFieldWidget field = new FlatTextFieldWidget(font, x, y, width, height, Component.literal("Hex Colour"))
                .withPrefix("#")
                .withMaxLength(6)
                .withInputTransform(FlatColorWidget::sanitizeHexInput)
                .withFilter(FlatColorWidget::isHexDigits)
                .withValidator(ColorSetting::isValidHex)
                .withSelectAllOnFocus(true)
                .withOnConfirm(onConfirm)
                .withOnCancel(onCancel)
                .withResponder(text -> {
                    if (ColorSetting.isValidHex(text) && onValidRgb != null) {
                        onValidRgb.accept(ColorSetting.parseRgb(text, initialRgb));
                    }
                });
        field.setValueSilent(hexDigits(initialRgb));
        return field;
    }

    public int getRgb() {
        return rgb;
    }

    public void setRgb(int rgb) {
        this.rgb = rgb & 0xFFFFFF;
        this.hexField.setValueSilent(hexDigits(this.rgb));
        this.hexField.setFocused(false);
    }

    public boolean isEditing() {
        return hexField.isFocused();
    }

    public String getEditBuffer() {
        return hexField.getValue();
    }

    public void cancelEditing() {
        hexField.setValueSilent(hexDigits(this.rgb));
        hexField.setFocused(false);
    }

    public void finishEditing() {
        if (!hexField.isFocused()) {
            return;
        }
        String text = hexField.getValue();
        if (ColorSetting.isValidHex(text)) {
            applyRgb(ColorSetting.parseRgb(text, rgb), false);
        } else {
            hexField.setValueSilent(hexDigits(this.rgb));
        }
        hexField.setFocused(false);
    }

    @Override
    public void setX(int x) {
        super.setX(x);
        hexField.setX(x);
    }

    @Override
    public void setY(int y) {
        super.setY(y);
        hexField.setY(y);
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            finishEditing();
        }
    }

    @Override
    public void playDownSound(SoundManager handler) {
        // Silence click sound on text area; swatch/reset play cleanly on action
    }

    @Override
    public void onClick(MouseButtonEvent click, boolean doubleClick) {
        double mx = click.x();
        hexField.active = this.active;
        if (isInHexBox(mx)) {
            hexField.onClick(click, doubleClick);
            return;
        }
        if (isInSwatch(mx)) {
            finishEditing();
            if (onOpenPicker != null) {
                onOpenPicker.run();
            }
            return;
        }
        if (isInReset(mx)) {
            finishEditing();
            if (rgb != defaultRgb) {
                applyRgb(defaultRgb, true);
            }
        }
    }

    @Override
    protected void onDrag(MouseButtonEvent click, double deltaX, double deltaY) {
        if (this.active && hexField.isFocused()) {
            hexField.onDrag(click, deltaX, deltaY);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        hexField.active = this.active;
        return hexField.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent charInput) {
        hexField.active = this.active;
        return hexField.charTyped(charInput);
    }

    /** Inserts text into the hex input (useful for tests and programmatic paste). */
    void insertHexText(String text) {
        hexField.insertText(text);
    }

    @Override
    protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
        int y = getY();
        int h = getHeight();
        boolean dimmed = !this.active;

        hexField.active = this.active;
        hexField.setX(getX());
        hexField.setY(y);
        hexField.render(context, mouseX, mouseY, delta);

        boolean hoveredAny = !dimmed && mouseY >= y && mouseY < y + h;
        boolean swatchHovered = hoveredAny && isInSwatch(mouseX);
        boolean resetHovered = hoveredAny && isInReset(mouseX);

        // ── Colour swatch ────────────────────────────────────────────────
        int sx = swatchX();
        int swatchColor = dimmed ? dimRgb(rgb) : (0xFF000000 | rgb);
        context.fill(sx + 1, y + 1, sx + SWATCH_WIDTH - 1, y + h - 1, swatchColor);
        int swatchBorder = dimmed ? UiStyle.BORDER_DISABLED : (swatchHovered ? UiStyle.TEXT_WHITE : 0x88FFFFFF);
        CompatibilityHelper.drawBorder(context, sx, y, SWATCH_WIDTH, h, swatchBorder);

        // ── Reset icon button ────────────────────────────────────────────
        int rx = resetX();
        boolean canReset = !dimmed && rgb != defaultRgb;
        int resetBg = canReset && resetHovered
                ? UiStyle.BUTTON_BACKGROUND_HOVERED
                : (dimmed ? UiStyle.INPUT_BACKGROUND_DISABLED : UiStyle.CARD_BACKGROUND);
        int resetBorder = canReset && resetHovered
                ? UiStyle.ACCENT_BLUE
                : (dimmed ? UiStyle.BORDER_DISABLED : UiStyle.BORDER_FAINT);
        int iconColor = canReset
                ? (resetHovered ? UiStyle.TEXT_WHITE : UiStyle.TEXT_MUTED)
                : UiStyle.TEXT_DISABLED;
        context.fill(rx, y, rx + RESET_WIDTH, y + h, resetBg);
        CompatibilityHelper.drawBorder(context, rx, y, RESET_WIDTH, h, resetBorder);
        UiIcons.REFRESH.draw(context, rx, y, RESET_WIDTH, h, iconColor);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        hexField.updateWidgetNarration(builder);
    }

    int swatchX() {
        return getX() + HEX_WIDTH + GAP;
    }

    int resetX() {
        return swatchX() + SWATCH_WIDTH + GAP;
    }

    private boolean isInHexBox(double mx) {
        return mx >= getX() && mx < getX() + HEX_WIDTH;
    }

    private boolean isInSwatch(double mx) {
        int sx = swatchX();
        return mx >= sx && mx < sx + SWATCH_WIDTH;
    }

    private boolean isInReset(double mx) {
        int rx = resetX();
        return mx >= rx && mx < rx + RESET_WIDTH;
    }

    private void applyRgbFromField(int newRgb) {
        applyRgb(newRgb, false);
    }

    private void applyRgb(int newRgb, boolean updateFieldText) {
        int masked = newRgb & 0xFFFFFF;
        boolean changed = masked != this.rgb;
        this.rgb = masked;
        if (updateFieldText) {
            hexField.setValueSilent(hexDigits(masked));
        }
        if (changed && onColorChanged != null) {
            onColorChanged.accept(masked);
        }
    }

    public static String hexDigits(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb & 0xFFFFFF);
    }

    static String sanitizeHexInput(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.digit(c, 16) >= 0) {
                out.append(Character.toUpperCase(c));
            }
        }
        return out.toString();
    }

    private static boolean isHexDigits(String text) {
        if (text == null || text.length() > 6) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.digit(text.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    private static int dimRgb(int rgb) {
        int r = ((rgb >> 16) & 0xFF) / 3;
        int g = ((rgb >> 8) & 0xFF) / 3;
        int b = (rgb & 0xFF) / 3;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
