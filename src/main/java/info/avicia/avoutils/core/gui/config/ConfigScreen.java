package info.avicia.avoutils.core.gui.config;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.config.ColorSetting;
import info.avicia.avoutils.core.config.ConfigSection;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.config.Setting;
import info.avicia.avoutils.core.config.Settings;
import info.avicia.avoutils.core.config.SliderSetting;
import info.avicia.avoutils.core.config.ToggleSetting;
import info.avicia.avoutils.core.gui.CompatibilityHelper;
import info.avicia.avoutils.core.gui.FlatButtonWidget;
import info.avicia.avoutils.core.gui.FlatColorWidget;
import info.avicia.avoutils.core.gui.FlatSliderWidget;
import info.avicia.avoutils.core.gui.FlatToggleWidget;
import info.avicia.avoutils.core.gui.ModalHost;
import info.avicia.avoutils.core.gui.ScrollViewport;
import info.avicia.avoutils.core.gui.UiStyle;
import info.avicia.avoutils.core.util.WynnPillUtil;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.features.updater.UpdateCheckResult;
import info.avicia.avoutils.features.updater.UpdateFeature;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;

/**
 * Configuration screen for AvoUtils
 */
public class ConfigScreen extends Screen {

    private final ModConfig config;
    private final Screen parent;
    private static final int SIDE_PADDING = 20;

    private final ScrollViewport viewport = new ScrollViewport();
    private FlatButtonWidget doneButton;
    // Built in init(), so extractRenderState() draws the layout the widgets were placed for
    private ConfigScreenLayout layout;
    // Each setting's control, so they can all be refreshed after a change
    private final List<SettingRow> rows = new ArrayList<>();
    // Sliders and modal colour drags update config continuously; written once on release/close
    private boolean unsavedChanges;
    private final ModalHost modalHost = new ModalHost();

    private record SettingRow(Setting setting, AbstractWidget control) {
    }

    public ConfigScreen() {
        this(null);
    }

    public ConfigScreen(Screen parent) {
        super(Component.literal("AvoUtils Configs"));
        this.config = AvoUtilsMod.getInstance().getConfig();
        this.parent = parent;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    protected void init() {
        viewport.clearTracked();
        rows.clear();
        int cardRight = width - SIDE_PADDING;

        AvoAuthService authService = AvoAuthService.getInstance();
        if (authService.getCachedGuildMember() == null) {
            authService.resolveGuildMembership().thenAccept(ignored -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    mc.execute(() -> {
                        if (mc.gui.screen() == this) {
                            this.rebuildWidgets();
                        }
                    });
                }
            });
        }

        // The Updates card is taller when it shows a button or status line, which moves Done down
        UpdateFeature updateFeature = AvoUtilsMod.getInstance().getFeature(UpdateFeature.class);
        UpdateFeature.UpdateState updateState = updateFeature != null ? updateFeature.getState() : null;
        layout = new ConfigScreenLayout(height, hasUpdateAction(updateState));

        // ── Settings: a card per section, a row per setting ─────────────
        for (ConfigSection section : ConfigSection.values()) {
            List<Setting> settings = Settings.inSection(section);
            for (int row = 0; row < settings.size(); row++) {
                Setting setting = settings.get(row);
                AbstractWidget control = createControl(setting, cardRight, layout.rowY(section, row));
                rows.add(new SettingRow(setting, addScrolling(control)));
            }
        }
        updateControls();

        // ── Updates ─────────────────────────────────────────────────────
        // The update/restart button is 18px tall, so it starts 2px above its row's line
        int actionY = layout.updateActionRowY() - 2;

        // Check for updates if unchecked or checking so update button appears once check completes
        if (updateFeature != null) {
            boolean networkingAllowed = WynncraftServerPolicy.isNetworkingAllowed();
            if (networkingAllowed && (updateState == UpdateFeature.UpdateState.UNCHECKED || updateState == UpdateFeature.UpdateState.CHECKING)) {
                updateFeature.checkForUpdate().thenAccept(res -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.execute(() -> {
                        if (mc.gui.screen() == this) {
                            this.rebuildWidgets();
                        }
                    });
                });
            }

            // Update or restart when that's possible, or try again after a failure
            switch (updateState) {
                case UPDATE_AVAILABLE -> {
                    UpdateCheckResult result = updateFeature.getLastCheckResult();
                    addUpdateButton(result != null ? "Update to v" + result.latestVersion() : "Update", actionY,
                            () -> {
                                this.onClose();
                                updateFeature.downloadAndApplyUpdate();
                            });
                }
                case READY_TO_RESTART -> addUpdateButton("Restart Now", actionY, () -> {
                    this.onClose();
                    updateFeature.requestRestart();
                });
                case CHECK_FAILED -> {
                    if (networkingAllowed) {
                        addUpdateButton("Try Again", actionY, () -> {
                            updateFeature.checkForUpdate(true);
                            this.rebuildWidgets();
                        });
                    }
                }
                case DOWNLOAD_FAILED -> addUpdateButton("Try Again", actionY, () -> {
                    this.onClose();
                    updateFeature.downloadAndApplyUpdate();
                });
                default -> {
                }
            }
        }

        // ── Bottom buttons ──────────────────────────────────────────────
        doneButton = addRenderableWidget(new FlatButtonWidget(
                width / 2 - 50, layout.doneY(), 100, ConfigScreenLayout.DONE_BUTTON_H,
                Component.literal("Done"),
                this::onClose
        ));

        viewport.update(layout.viewportTop(), layout.viewportBottom(), layout.contentHeight());
        modalHost.resize(minecraft, width, height);
    }

    private void addUpdateButton(String label, int y, Runnable onPress) {
        addScrolling(new FlatButtonWidget(width - SIDE_PADDING - 110, y, 100, 18, Component.literal(label), onPress));
    }

    /**
     * Adds a card control that scrolls with the viewport. These aren't drawable children because
     * {@link #extractRenderState} draws them clipped to the viewport.
     */
    private <T extends AbstractWidget> T addScrolling(T widget) {
        return addWidget(viewport.track(widget));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        context.fill(0, 0, width, height, UiStyle.SCREEN_BACKGROUND);

        CompatibilityHelper.drawScreenTitle(context, font, width, "\u00a7b\u00a7lAVOUTILS \u00a7f\u00a7lCONFIGS");

        int cardLeft = SIDE_PADDING;
        int cardRight = width - SIDE_PADDING;

        viewport.enableScissor(context, 0, width);

        // ── Settings: a card per section, a label per row ───────────────
        for (ConfigSection section : ConfigSection.values()) {
            int y = drawSectionCard(context, section);
            List<Setting> settings = Settings.inSection(section);
            for (int row = 0; row < settings.size(); row++) {
                Setting setting = settings.get(row);
                // 8px text, centred on the 16px row
                int textY = y + ConfigScreenLayout.rowOffset(row) + 4;
                CompatibilityHelper.drawTextWithShadow(context, font,
                        Component.literal("\u00a77" + setting.label()), cardLeft + 16, textY, 0xFFFFFFFF);
                if (setting instanceof SliderSetting slider) {
                    drawRightText(context, slider.format(config), cardRight - 13, textY, UiStyle.ACCENT_BLUE);
                }
            }
        }

        // ── Updates ─────────────────────────────────────────────────────
        UpdateFeature updateFeature = AvoUtilsMod.getInstance().getFeature(UpdateFeature.class);
        UpdateFeature.UpdateState updateState = updateFeature != null ? updateFeature.getState() : null;
        int statusY = layout.updateActionRowY() - viewport.getOffset() + 4;

        // Show update status text only when an action or status is present
        if (layout.updateCardHasAction() && updateFeature != null) {
            if (updateState == UpdateFeature.UpdateState.UPDATE_AVAILABLE) {
                UpdateCheckResult result = updateFeature.getLastCheckResult();
                if (result != null) {
                    CompatibilityHelper.drawTextWithShadow(context, font,
                            Component.literal("\u00a7aUpdate available: v" + result.latestVersion()),
                            cardLeft + 16, statusY, 0xFFFFFFFF);
                }
            } else if (updateState == UpdateFeature.UpdateState.DOWNLOADING) {
                CompatibilityHelper.drawTextWithShadow(context, font,
                        Component.literal("\u00a77Downloading update..."),
                        cardLeft + 16, statusY, 0xFFFFFFFF);
            } else if (updateState == UpdateFeature.UpdateState.READY_TO_RESTART) {
                CompatibilityHelper.drawTextWithShadow(context, font,
                        Component.literal("\u00a7aUpdate ready — restart to apply"),
                        cardLeft + 16, statusY, 0xFFFFFFFF);
            } else if (updateState == UpdateFeature.UpdateState.CHECK_FAILED) {
                CompatibilityHelper.drawTextWithShadow(context, font,
                        Component.literal("\u00a7cUpdate check failed"),
                        cardLeft + 16, statusY, 0xFFFFFFFF);
            } else if (updateState == UpdateFeature.UpdateState.DOWNLOAD_FAILED) {
                CompatibilityHelper.drawTextWithShadow(context, font,
                        Component.literal("\u00a7cUpdate download failed"),
                        cardLeft + 16, statusY, 0xFFFFFFFF);
            }
        }

        Runnable widgets = () -> {
            viewport.renderTracked(context);
            context.disableScissor();
            viewport.drawScrollbar(context, cardRight + 6);

            // Fixed widgets (Done)
            super.extractRenderState(context);
        };
        // Nothing behind an open modal reacts to the cursor
        if (modalHost.isOpen()) {
            context.extractWithoutMouse(widgets);
        } else {
            widgets.run();
        }

        // Active modal overlay on top of everything
        modalHost.render(context, width, height);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        if (modalHost.isOpen()) {
            return modalHost.mouseClicked(click, doubleClick);
        }
        // Controls scrolled under the title or Done button are clipped there, so they must not take
        // the click; outside the viewport only Done is interactive
        if (!viewport.contains(click.y())) {
            finishColorEdits();
            if (doneButton != null && doneButton.mouseClicked(click, doubleClick)) {
                setFocused(doneButton);
                return true;
            }
            setFocused(null);
            return false;
        }
        boolean handled = super.mouseClicked(click, doubleClick);
        if (!handled) {
            finishColorEdits();
            setFocused(null);
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modalHost.isOpen()) {
            return modalHost.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        return viewport.scroll(verticalAmount) || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (modalHost.isOpen()) {
            return modalHost.mouseDragged(click, deltaX, deltaY);
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (modalHost.isOpen()) {
            return modalHost.mouseReleased(click);
        }
        boolean handled = super.mouseReleased(click);
        savePendingChanges();
        return handled;
    }

    @Override
    public void removed() {
        finishColorEdits();
        modalHost.close();
        savePendingChanges();
        super.removed();
    }

    private void savePendingChanges() {
        if (unsavedChanges) {
            unsavedChanges = false;
            config.save();
        }
    }

    private void finishColorEdits() {
        for (SettingRow row : rows) {
            if (row.control() instanceof FlatColorWidget colorWidget && colorWidget.isEditing()) {
                colorWidget.finishEditing();
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (modalHost.isOpen()) {
            return modalHost.keyPressed(keyInput);
        }
        if (keyInput.isEscape()) {
            if (getFocused() instanceof FlatColorWidget colorWidget && colorWidget.isEditing()) {
                colorWidget.cancelEditing();
                setFocused(null);
                return true;
            }
            this.onClose();
            return true;
        }
        return super.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent charInput) {
        if (modalHost.isOpen()) {
            return modalHost.charTyped(charInput);
        }
        return super.charTyped(charInput);
    }

    @Override
    public boolean preeditUpdated(PreeditEvent preedit) {
        if (modalHost.isOpen()) {
            return modalHost.preeditUpdated(preedit);
        }
        return super.preeditUpdated(preedit);
    }

    @Override
    public boolean isInputCaptured() {
        return modalHost.isOpen() ? modalHost.isInputCaptured() : super.isInputCaptured();
    }

    private void drawRightText(GuiGraphicsExtractor context, String text, int rightX, int y, int color) {
        int width = font.width(Component.literal(text));
        CompatibilityHelper.drawTextWithShadow(context, font,
                Component.literal(text), rightX - width, y, color);
    }

    /**
     * Draws a section's card at its scrolled position and returns that Y, which the card's rows are
     * placed from.
     */
    private int drawSectionCard(GuiGraphicsExtractor context, ConfigSection section) {
        int y = layout.top(section) - viewport.getOffset();
        int cardH = layout.height(section);
        int cardLeft = SIDE_PADDING;
        int cardRight = width - SIDE_PADDING;
        int cardY = y + 2;

        context.fill(cardLeft, cardY, cardRight, cardY + cardH, UiStyle.CARD_BACKGROUND);

        CompatibilityHelper.drawBorder(context, cardLeft, cardY,
                cardRight - cardLeft, cardH, UiStyle.BORDER_FAINT);

        context.fill(cardLeft, cardY + 1, cardLeft + 2, cardY + cardH - 1, UiStyle.ACCENT_BAR);

        CompatibilityHelper.drawTextWithShadow(context, font,
                Component.literal("\u00a7b\u00a7l" + section.title()), cardLeft + 16, cardY + 11, 0xFFFFFFFF);
        return y;
    }

    private static boolean hasUpdateAction(UpdateFeature.UpdateState state) {
        return state == UpdateFeature.UpdateState.UPDATE_AVAILABLE
                || state == UpdateFeature.UpdateState.READY_TO_RESTART
                || state == UpdateFeature.UpdateState.DOWNLOADING
                || state == UpdateFeature.UpdateState.CHECK_FAILED
                || state == UpdateFeature.UpdateState.DOWNLOAD_FAILED;
    }

    /**
     * Creates the control for a setting's row: a toggle on the row's line, a slider centred on it,
     * or an inline hex/swatch/reset colour control.
     */
    private AbstractWidget createControl(Setting setting, int cardRight, int rowY) {
        return switch (setting) {
            case ToggleSetting toggle -> new FlatToggleWidget(cardRight - 40, rowY, 30, 16, toggle.get(config),
                    checked -> toggle.change(config, checked, this::updateControls, message -> {
                        WynnPillUtil.sendErrorFeedback("AvoUtils", message);
                        updateControls();
                    }));
            case SliderSetting slider -> new FlatSliderWidget(cardRight - 170, rowY + 3, 120, 10,
                    slider.min(), slider.max(), slider.get(config),
                    value -> { slider.set(config, value); unsavedChanges = true; });
            case ColorSetting color -> new FlatColorWidget(font, cardRight - FlatColorWidget.WIDTH - 10, rowY + 1,
                    color.getRgb(config), color.defaultRgb(),
                    rgb -> { color.setRgb(config, rgb); config.save(); },
                    () -> openColorPicker(color));
        };
    }

    private void openColorPicker(ColorSetting color) {
        finishColorEdits();
        ColorPickerModal modal = new ColorPickerModal(
                color.label().toUpperCase(Locale.ROOT),
                color.getRgb(config),
                color.defaultRgb(),
                rgb -> {
                    color.setRgb(config, rgb);
                    unsavedChanges = true;
                    updateControls();
                },
                this::closeModal);
        modalHost.open(modal, minecraft, width, height);
    }

    private void closeModal() {
        modalHost.close();
        savePendingChanges();
        updateControls();
    }

    /**
     * Matches the controls to the config: toggles show the stored value (a guild-only toggle a
     * non-member tried to turn on goes back off), and controls whose setting isn't editable are
     * disabled.
     */
    private void updateControls() {
        AvoAuthService authService = AvoAuthService.getInstance();
        boolean guildAccess = authService.isGuildMember() || authService.getCachedGuildMember() == null;
        for (SettingRow row : rows) {
            if (row.setting() instanceof ToggleSetting toggle && row.control() instanceof FlatToggleWidget control) {
                control.setChecked(toggle.get(config));
            } else if (row.setting() instanceof ColorSetting color && row.control() instanceof FlatColorWidget control
                    && !control.isEditing()) {
                control.setRgb(color.getRgb(config));
            }
            boolean editable = row.setting().isEditable(config, guildAccess);
            row.control().active = editable;
            if (!editable && row.control() instanceof FlatColorWidget control && control.isEditing()) {
                control.cancelEditing();
            }
        }
    }
}
