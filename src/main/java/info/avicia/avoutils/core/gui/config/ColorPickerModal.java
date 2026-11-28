package info.avicia.avoutils.core.gui.config;

import com.mojang.blaze3d.platform.InputConstants;
import info.avicia.avoutils.core.gui.CompatibilityHelper;
import info.avicia.avoutils.core.gui.FlatButtonWidget;
import info.avicia.avoutils.core.gui.FlatColorWidget;
import info.avicia.avoutils.core.gui.FlatTextFieldWidget;
import info.avicia.avoutils.core.gui.ModalOverlay;
import info.avicia.avoutils.core.gui.UiIcons;
import info.avicia.avoutils.core.gui.UiStyle;
import info.avicia.avoutils.features.chatbridge.ChatBridgeFormatter;
import java.awt.Color;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Modal colour picker overlay for {@link ConfigScreen}: live chat bridge preview, interactive
 * 2D saturation/brightness square, hue rainbow bar, curated preset swatches, and reset/done controls.
 */
public class ColorPickerModal extends Screen implements ModalOverlay {

    public static final int[] PRESETS = {
            0x55FFFF, // Aqua (Default)
            0x00AAAA, // Dark Aqua
            0x55FF55, // Green
            0x00AA00, // Dark Green
            0xFFFF55, // Yellow
            0xFFAA00, // Gold
            0xFF5555, // Red
            0xFF55FF, // Light Purple
            0x5865F2, // Discord Blurple
            0xB388FF, // Lavender
            0x8A9CFE, // Periwinkle
            0x38BDF8, // Sky Blue
            0x2DD4BF, // Mint
            0xFB7185, // Coral
            0xFDBA74, // Peach
            0xFFFFFF  // White
    };

    private static final int GRADIENT_STEP = 2;

    private final String headerTitle;
    private final int defaultRgb;
    private final IntConsumer onColorChanged;
    private final Runnable onCloseAction;

    private ColorPickerModalLayout layout;
    private FlatTextFieldWidget hexField;
    private FlatButtonWidget resetButton;

    private int currentRgb;
    private float hue;
    private float saturation;
    private float brightness;
    private boolean draggingSb;
    private boolean draggingHue;

    public ColorPickerModal(
            String headerTitle,
            int initialRgb,
            int defaultRgb,
            IntConsumer onColorChanged,
            Runnable onCloseAction) {
        super(Minecraft.getInstance(), Minecraft.getInstance().font, Component.literal(headerTitle));
        this.headerTitle = headerTitle;
        this.defaultRgb = defaultRgb & 0xFFFFFF;
        this.onColorChanged = onColorChanged;
        this.onCloseAction = onCloseAction;
        setRgbInternal(initialRgb, false, false);
    }

    @Override
    public void initModal(Minecraft client, int width, int height) {
        this.width = width;
        this.height = height;
        this.rebuildWidgets();
    }

    @Override
    protected void init() {
        layout = new ColorPickerModalLayout(width, height);
        boolean wasHexFocused = hexField != null && hexField.isFocused();

        FlatButtonWidget closeButton = new FlatButtonWidget(
                layout.closeButtonX(), layout.closeButtonY(),
                ColorPickerModalLayout.CLOSE_BUTTON_SIZE, ColorPickerModalLayout.CLOSE_BUTTON_SIZE,
                Component.empty(), onCloseAction).withIcon(UiIcons.CROSS);
        closeButton.setDanger(true);
        closeButton.setBorderless(true);
        addRenderableWidget(closeButton);

        hexField = FlatColorWidget.createHexField(
                font,
                layout.hexFieldX(), layout.hexFieldY(),
                layout.hexFieldW(), layout.hexFieldH(),
                currentRgb,
                rgb -> setRgbInternal(rgb, true, false),
                onCloseAction,
                this::revertHexField);
        if (wasHexFocused) {
            hexField.setFocused(true);
            setFocused(hexField);
        }
        addRenderableWidget(hexField);

        resetButton = addRenderableWidget(new FlatButtonWidget(
                layout.resetButtonX(), layout.footerY(),
                ColorPickerModalLayout.FOOTER_BUTTON_W, ColorPickerModalLayout.FOOTER_H,
                Component.literal("Reset"), () -> setRgbInternal(defaultRgb, true, true)));

        addRenderableWidget(new FlatButtonWidget(
                layout.doneButtonX(), layout.footerY(),
                ColorPickerModalLayout.FOOTER_BUTTON_W, ColorPickerModalLayout.FOOTER_H,
                Component.literal("\u00a7aDone"), onCloseAction));

        updateResetState();
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        CompatibilityHelper.drawModalFrame(context, layout.modalX(), layout.modalY(), layout.modalW(), layout.modalH());

        // Header title
        context.drawCenteredString(font, Component.literal("\u00a7b\u00a7l" + headerTitle),
                width / 2, layout.titleY(), UiStyle.TEXT_WHITE);

        int cx = layout.contentX();
        int cw = layout.contentW();

        // ── Live preview strip ───────────────────────────────────────────
        int py = layout.previewY();
        context.fill(cx, py, cx + cw, py + ColorPickerModalLayout.PREVIEW_H, 0xCC000000);
        CompatibilityHelper.drawBorder(context, cx, py, cw, ColorPickerModalLayout.PREVIEW_H, UiStyle.BORDER_FAINT);
        Component preview = ChatBridgeFormatter.formatPreview(currentRgb);
        context.enableScissor(cx + 2, py + 1, cx + cw - 2, py + ColorPickerModalLayout.PREVIEW_H - 1);
        CompatibilityHelper.drawTextWithShadow(context, font, preview, cx + 6, py + 6, UiStyle.TEXT_WHITE);
        context.disableScissor();

        // ── 2D Saturation / Brightness box ───────────────────────────────
        int sbY = layout.sbY();
        int sbH = layout.sbH();
        for (int dx = 0; dx < cw; dx += GRADIENT_STEP) {
            int stripEnd = Math.min(cw, dx + GRADIENT_STEP);
            float s = cw <= 1 ? 0f : dx / (float) (cw - 1);
            int topColor = 0xFF000000 | (Color.HSBtoRGB(hue, s, 1.0f) & 0xFFFFFF);
            context.fillGradient(cx + dx, sbY, cx + stripEnd, sbY + sbH, topColor, 0xFF000000);
        }
        CompatibilityHelper.drawBorder(context, cx, sbY, cw, sbH, UiStyle.BORDER_FAINT);

        int markerX = cx + Math.round(saturation * (cw - 1));
        int markerY = sbY + Math.round((1.0f - brightness) * (sbH - 1));
        context.fill(markerX - 3, markerY - 3, markerX + 4, markerY + 4, 0xFF000000);
        context.fill(markerX - 2, markerY - 2, markerX + 3, markerY + 3, 0xFFFFFFFF);
        context.fill(markerX - 1, markerY - 1, markerX + 2, markerY + 2, 0xFF000000 | currentRgb);

        // ── Horizontal Hue rainbow bar ───────────────────────────────────
        int hueY = layout.hueY();
        for (int dx = 0; dx < cw; dx += GRADIENT_STEP) {
            int stripEnd = Math.min(cw, dx + GRADIENT_STEP);
            float h = cw <= 1 ? 0f : dx / (float) (cw - 1);
            int stripColor = 0xFF000000 | (Color.HSBtoRGB(h, 1.0f, 1.0f) & 0xFFFFFF);
            context.fill(cx + dx, hueY, cx + stripEnd, hueY + ColorPickerModalLayout.HUE_H, stripColor);
        }
        CompatibilityHelper.drawBorder(context, cx, hueY, cw, ColorPickerModalLayout.HUE_H, UiStyle.BORDER_FAINT);

        int hueHandleX = cx + Math.round(hue * (cw - 1));
        context.fill(hueHandleX - 2, hueY - 1, hueHandleX + 3, hueY + ColorPickerModalLayout.HUE_H + 1, 0xFF000000);
        context.fill(hueHandleX - 1, hueY, hueHandleX + 2, hueY + ColorPickerModalLayout.HUE_H, 0xFFFFFFFF);

        // ── Curated preset swatches (2 x 8) ──────────────────────────────
        int cellW = layout.presetCellW();
        int hoveredPreset = layout.presetIndexAt(mouseX, mouseY, PRESETS.length);
        for (int i = 0; i < PRESETS.length; i++) {
            int px = layout.presetX(i);
            int presetY = layout.presetY(i);
            int preset = PRESETS[i];
            context.fill(px + 1, presetY + 1, px + cellW - 1, presetY + ColorPickerModalLayout.PRESET_H - 1,
                    0xFF000000 | preset);
            boolean selected = preset == currentRgb;
            boolean hovered = i == hoveredPreset;
            int borderColor = selected ? 0xFFFFFFFF : (hovered ? 0xCCFFFFFF : 0x55000000);
            CompatibilityHelper.drawBorder(context, px, presetY, cellW, ColorPickerModalLayout.PRESET_H, borderColor);
        }

        // ── Footer swatch (editable hex field is a renderable child widget) ──
        int sx = layout.footerSwatchX();
        int sy = layout.footerSwatchY();
        context.fill(sx + 1, sy + 1, sx + 13, sy + 13, 0xFF000000 | currentRgb);
        CompatibilityHelper.drawBorder(context, sx, sy, 14, 14, 0x88FFFFFF);

        updateResetState();
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        double mx = click.x();
        double my = click.y();
        if (!layout.inModal(mx, my)) {
            onCloseAction.run();
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (layout.inSbBox(mx, my)) {
                unfocusHexField();
                draggingSb = true;
                updateSbFromMouse(mx, my);
                return true;
            }
            if (layout.inHueBar(mx, my)) {
                unfocusHexField();
                draggingHue = true;
                updateHueFromMouse(mx);
                return true;
            }
            int presetIdx = layout.presetIndexAt(mx, my, PRESETS.length);
            if (presetIdx >= 0) {
                unfocusHexField();
                setRgbInternal(PRESETS[presetIdx], true, true);
                return true;
            }
        }
        boolean handled = super.mouseClicked(click, doubleClick);
        if (!handled) {
            unfocusHexField();
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (draggingSb) {
                updateSbFromMouse(click.x(), click.y());
                return true;
            }
            if (draggingHue) {
                updateHueFromMouse(click.x());
                return true;
            }
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingSb = false;
            draggingHue = false;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (hexField != null && hexField.isFocused()) {
            if (hexField.keyPressed(keyInput)) {
                return true;
            }
        }
        if (keyInput.isEscape() || keyInput.isConfirmation()) {
            onCloseAction.run();
            return true;
        }
        return super.keyPressed(keyInput);
    }

    private void updateSbFromMouse(double mouseX, double mouseY) {
        saturation = clamp01((float) ((mouseX - layout.contentX()) / Math.max(1, layout.contentW() - 1)));
        brightness = 1.0f - clamp01((float) ((mouseY - layout.sbY()) / Math.max(1, layout.sbH() - 1)));
        applyHsb();
    }

    private void updateHueFromMouse(double mouseX) {
        hue = clamp01((float) ((mouseX - layout.contentX()) / Math.max(1, layout.contentW() - 1)));
        applyHsb();
    }

    private void applyHsb() {
        int newRgb = Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
        if (newRgb != currentRgb) {
            currentRgb = newRgb;
            if (hexField != null) {
                hexField.setValueSilent(FlatColorWidget.hexDigits(currentRgb));
            }
            if (onColorChanged != null) {
                onColorChanged.accept(currentRgb);
            }
        }
    }

    private void setRgbInternal(int rawRgb, boolean notify, boolean syncHexField) {
        int masked = rawRgb & 0xFFFFFF;
        boolean changed = masked != currentRgb;
        currentRgb = masked;
        float[] hsb = Color.RGBtoHSB((masked >> 16) & 0xFF, (masked >> 8) & 0xFF, masked & 0xFF, null);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
        if (syncHexField && hexField != null) {
            hexField.setValueSilent(FlatColorWidget.hexDigits(currentRgb));
            unfocusHexField();
        }
        if (notify && changed && onColorChanged != null) {
            onColorChanged.accept(currentRgb);
        }
    }

    private void revertHexField() {
        if (hexField != null) {
            hexField.setValueSilent(FlatColorWidget.hexDigits(currentRgb));
            unfocusHexField();
        }
    }

    private void unfocusHexField() {
        if (hexField != null && hexField.isFocused()) {
            if (!hexField.isValid()) {
                hexField.setValueSilent(FlatColorWidget.hexDigits(currentRgb));
            }
            hexField.setFocused(false);
        }
        if (getFocused() == hexField) {
            setFocused(null);
        }
    }

    private void updateResetState() {
        if (resetButton != null) {
            resetButton.active = currentRgb != defaultRgb;
        }
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
