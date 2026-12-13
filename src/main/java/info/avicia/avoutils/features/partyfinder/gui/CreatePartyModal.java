package info.avicia.avoutils.features.partyfinder.gui;

import info.avicia.avoutils.features.partyfinder.api.PartyData;
import info.avicia.avoutils.features.partyfinder.api.PartyFinderClient;
import info.avicia.avoutils.features.partyfinder.RoleIconUtil;
import info.avicia.avoutils.core.gui.FlatButtonWidget;
import info.avicia.avoutils.core.gui.UiStyle;
import info.avicia.avoutils.core.party.InGamePartyTracker;
import info.avicia.avoutils.core.util.PlayerUtil;
import info.avicia.avoutils.core.gui.CompatibilityHelper;
import info.avicia.avoutils.core.gui.FlatSliderWidget;
import info.avicia.avoutils.core.gui.FlatTextFieldWidget;
import info.avicia.avoutils.core.gui.FlatToggleWidget;
import info.avicia.avoutils.core.gui.ScrollViewport;
import info.avicia.avoutils.core.gui.UiIcons;
import info.avicia.avoutils.features.partyfinder.gui.CreatePartyModalLayout.Row;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import info.avicia.avoutils.core.gui.ModalOverlay;
import info.avicia.avoutils.core.util.ClientThread;

/**
 * Modal overlay for creating or editing a party
 */
public class CreatePartyModal extends Screen implements ModalOverlay {

    private static final String[] ACTIVITIES = {"NOTG", "NOL", "TCC", "TNA", "WTP"};
    private static final String[] REGIONS = {"NA", "EU", "AS"};

    private final PartyListScreen parent;
    private final PartyFinderClient apiClient;
    private final PartyData partyToEdit; // null if creating, non-null if editing

    // Modal dimensions, copied from the layout built in init()
    private CreatePartyModalLayout layout;
    private int modalX, modalY, modalW, modalH;

    // Scrolling body
    private final ScrollViewport bodyViewport = new ScrollViewport();
    private FlatButtonWidget closeButton;
    private FlatButtonWidget saveButton;

    // Form state
    private final Set<String> selectedActivities = new HashSet<>();
    private String selectedRole = "dps";
    private String initialRole = null;
    private int reservedSlots = 0;
    private final Set<String> selectedRegions = new HashSet<>();
    private FlatTextFieldWidget noteField;
    private boolean ping = true;

    private String statusMessage = null;
    private int statusColor = 0xFFFFFF;
    private List<FormattedCharSequence> wrappedStatus = null;
    private boolean submitting = false;

    // Button references for visual toggling
    private final List<FlatButtonWidget> activityButtons = new ArrayList<>();
    private final List<FlatButtonWidget> roleButtons = new ArrayList<>();
    private final List<FlatButtonWidget> regionButtons = new ArrayList<>();

    public CreatePartyModal(PartyListScreen parent, PartyFinderClient apiClient) {
        this(parent, apiClient, null);
    }

    public CreatePartyModal(PartyListScreen parent, PartyFinderClient apiClient, PartyData partyToEdit) {
        super(Minecraft.getInstance(), Minecraft.getInstance().font,
                Component.literal(partyToEdit != null ? "Edit Party" : "Create Party"));
        this.parent = parent;
        this.apiClient = apiClient;
        this.partyToEdit = partyToEdit;

        if (partyToEdit != null) {
            if (partyToEdit.activities != null) {
                this.selectedActivities.addAll(partyToEdit.activities);
            }
            if (partyToEdit.region != null && !partyToEdit.region.isEmpty()) {
                for (String part : partyToEdit.region.split("/")) {
                    String trimmed = part.trim().toUpperCase();
                    if (trimmed.equals("NA") || trimmed.equals("EU") || trimmed.equals("AS")) {
                        this.selectedRegions.add(trimmed);
                    }
                }
            }
            this.ping = partyToEdit.ping;

            if (partyToEdit.members != null) {
                for (PartyData.MemberData member : partyToEdit.members.values()) {
                    if (member != null && PlayerUtil.isSelf(member.name)) {
                        this.selectedRole = member.role != null ? member.role.toLowerCase(Locale.ROOT) : "dps";
                        this.initialRole = this.selectedRole;
                        break;
                    }
                }
            }
        }
    }

    @Override
    public void initModal(Minecraft client, int width, int height) {
        this.width = width;
        this.height = height;
        this.rebuildWidgets();
    }

    @Override
    protected void init() {
        layout = new CreatePartyModalLayout(width, height, partyToEdit != null);
        modalW = layout.modalW();
        modalH = layout.modalH();
        modalX = layout.modalX();
        modalY = layout.modalY();
        bodyViewport.clearTracked();

        closeButton = new FlatButtonWidget(layout.closeButtonX(), layout.closeButtonY(),
                CreatePartyModalLayout.CLOSE_BUTTON_SIZE, CreatePartyModalLayout.CLOSE_BUTTON_SIZE,
                Component.empty(), () -> parent.closeModal()).withIcon(UiIcons.CROSS);
        closeButton.setDanger(true);
        closeButton.setBorderless(true);
        addRenderableWidget(closeButton);

        // Activity selection
        int y = layout.rowTop(Row.ACTIVITY);
        int btnX = modalX + modalW - 250;
        activityButtons.clear();
        for (String activity : ACTIVITIES) {
            FlatButtonWidget btn = new FlatButtonWidget(btnX, y + 8, 42, 18, Component.literal(activity), () -> toggleActivity(activity));
            activityButtons.add(btn);
            addBody(btn);
            btnX += 47;
        }

        // Role selection
        y = layout.rowTop(Row.ROLE);
        btnX = modalX + modalW - 255;
        roleButtons.clear();
        for (int i = 0; i < RoleIconUtil.ROLE_LABELS.length; i++) {
            final String roleVal = RoleIconUtil.ROLE_VALUES[i];
            String icon = RoleIconUtil.getStyledRolePrefix(roleVal);
            FlatButtonWidget btn = new FlatButtonWidget(btnX, y + 8, 55, 18, Component.literal(icon + " " + RoleIconUtil.ROLE_LABELS[i]), () -> selectRole(roleVal));
            switch (roleVal) {
                case "dps" -> btn.setSelectedColors(0xFFFF4D4D, 0x25FF4D4D, 0xFFFF4D4D);
                case "healer" -> btn.setSelectedColors(0xFFFF66FF, 0x25FF66FF, 0xFFFF66FF);
                case "tank" -> btn.setSelectedColors(0xFF5555FF, 0x255555FF, 0xFF5555FF);
                case "other" -> btn.setSelectedColors(0xFF888888, 0x25888888, 0xFF888888);
            }
            roleButtons.add(btn);
            addBody(btn);
            btnX += 60;
        }

        // Region buttons
        y = layout.rowTop(Row.REGION);
        btnX = modalX + modalW - 180;
        regionButtons.clear();
        for (String reg : REGIONS) {
            final String r = reg;
            FlatButtonWidget btn = new FlatButtonWidget(btnX, y + 8, 50, 18, Component.literal(reg), () -> toggleRegion(r));
            regionButtons.add(btn);
            addBody(btn);
            btnX += 55;
        }

        // Note field
        y = layout.rowTop(Row.NOTE);
        String currentNote = (noteField != null) ? noteField.getValue() : (partyToEdit != null && partyToEdit.note != null ? partyToEdit.note : "");
        boolean wasFocused = (noteField != null && noteField.isFocused());
        noteField = new FlatTextFieldWidget(font, modalX + 16, y + 21, modalW - 32, 16, Component.literal("Note"))
                .withHint(Component.literal("Note (optional)"))
                .withMaxLength(200);
        noteField.setValueSilent(currentNote);
        noteField.setFocused(wasFocused);
        if (wasFocused) {
            setFocused(noteField);
        }
        addBody(noteField);

        // Reserved slots
        if (partyToEdit == null) {
            y = layout.rowTop(Row.RESERVED);
            int minReserved = Math.min(3, otherInGameMembers().size());
            if (reservedSlots < minReserved) {
                reservedSlots = minReserved;
            }

            FlatSliderWidget reservedSlider = new FlatSliderWidget(modalX + 120, y + 8, modalW - 155, 18, minReserved, 3, reservedSlots, val -> {
                reservedSlots = val;
            });
            reservedSlider.active = minReserved < 3;
            addBody(reservedSlider);
        }

        // Ping toggle
        y = layout.rowTop(Row.PING);
        FlatToggleWidget pingToggle = new FlatToggleWidget(modalX + modalW - 50, y + 8, 30, 16, ping, val -> {
            ping = val;
        });
        addBody(pingToggle);

        // Submit
        saveButton = new FlatButtonWidget(modalX + (modalW - 80) / 2, layout.saveY(), 80, CreatePartyModalLayout.SAVE_BUTTON_H, Component.literal(partyToEdit != null ? "§aSave" : "§aCreate"), () -> submit());
        addRenderableWidget(saveButton);
        updateWrappedStatus();
        updateBodyViewport();
    }

    /**
     * Adds a form widget that scrolls with the body. These aren't drawable children because
     * {@link #render} draws them clipped to the body.
     */
    private <T extends AbstractWidget> T addBody(T widget) {
        return addWidget(bodyViewport.track(widget));
    }

    /**
     * Fits the scrolling body between the header and the status text (or the Save button when
     * there's no status), so every card stays reachable when the modal is clamped.
     */
    private void updateBodyViewport() {
        int statusLines = hasWrappedStatus() ? wrappedStatus.size() : 0;
        bodyViewport.update(layout.bodyTop(), layout.bodyBottom(statusLines), layout.bodyContentHeight());
    }

    private boolean hasWrappedStatus() {
        return statusMessage != null && wrappedStatus != null && !wrappedStatus.isEmpty();
    }

    // ── Form actions ─────────────────────────────────────────────────────

    private void toggleActivity(String activity) {
        if (!selectedActivities.remove(activity)) {
            selectedActivities.add(activity);
        }
    }

    private void selectRole(String role) {
        selectedRole = role;
    }

    private void toggleRegion(String region) {
        if (!selectedRegions.remove(region)) {
            selectedRegions.add(region);
        }
    }

    public void onInGamePartyChanged() {
        if (partyToEdit == null && !submitting) {
            rebuildWidgets();
        }
    }

    private void submit() {
        if (submitting) return;

        if (selectedActivities.isEmpty()) {
            setStatus("Select at least one activity!", 0xFFFF5555);
            return;
        }

        // Validate party size if creating
        List<String> otherMembers = List.of();
        if (partyToEdit == null) {
            otherMembers = otherInGameMembers();
            if (otherMembers.size() >= 4) {
                setStatus("Your in-game party has too many players (max 4)!", 0xFFFF5555);
                return;
            }
            if (reservedSlots < otherMembers.size()) {
                reservedSlots = otherMembers.size();
            }
        }

        submitting = true;
        setStatus(partyToEdit != null ? "Saving party..." : "Creating party...", 0xFFAAAA00);

        String region = null;
        if (!selectedRegions.isEmpty()) {
            List<String> sortedRegions = new ArrayList<>();
            for (String r : REGIONS) {
                if (selectedRegions.contains(r)) sortedRegions.add(r);
            }
            region = String.join("/", sortedRegions);
        }
        String note = noteField.getValue().trim().isEmpty() ? null : noteField.getValue().trim();

        if (partyToEdit != null) {
            long[] updatedPartyId = {partyToEdit.partyId};
            apiClient.editParty(
                    partyToEdit.partyId,
                    new ArrayList<>(selectedActivities),
                    region,
                    note,
                    ping
            ).thenCompose(resp -> {
                if (!resp.ok) {
                    return CompletableFuture.completedFuture(resp);
                }
                if (resp.data != null && resp.data.partyId != null) {
                    updatedPartyId[0] = resp.data.partyId;
                }
                if (!selectedRole.equalsIgnoreCase(initialRole)) {
                    return apiClient.joinParty(updatedPartyId[0], selectedRole);
                }
                return CompletableFuture.completedFuture(resp);
            }).thenAccept(resp -> {
                ClientThread.run(() -> {
                    submitting = false;
                    parent.getPartySyncer().updateTrackedPartyId(updatedPartyId[0]);
                    if (resp.ok) {
                        parent.closeModal();
                    } else {
                        setStatus(resp.error != null ? resp.error : "Failed to edit party.", 0xFFFF5555);
                    }
                });
            }).exceptionally(ex -> {
                ClientThread.run(() -> {
                    submitting = false;
                    setStatus("Network error: " + (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()), 0xFFFF5555);
                });
                return null;
            });
        } else {
            List<String> initialInGameMembers = List.copyOf(otherMembers);
            int extraReservedSlots = Math.max(0, reservedSlots - initialInGameMembers.size());
            apiClient.createParty(
                    selectedRole,
                    new ArrayList<>(selectedActivities),
                    region,
                    note,
                    extraReservedSlots,
                    initialInGameMembers,
                    ping
            ).thenAccept(resp -> {
                ClientThread.run(() -> {
                    submitting = false;
                    if (resp.ok) {
                        if (resp.data != null && resp.data.partyId != null) {
                            // The backend only lists the in-game members in the guild or an allied guild
                            List<String> listed = resp.data.ingameMembers != null
                                    ? resp.data.ingameMembers : initialInGameMembers;
                            parent.getPartySyncer().trackParty(resp.data.partyId, listed);
                        }
                        parent.closeModal();
                    } else {
                        setStatus(resp.error != null ? resp.error : "Failed to create party.", 0xFFFF5555);
                    }
                });
            }).exceptionally(ex -> {
                ClientThread.run(() -> {
                    submitting = false;
                    setStatus("Network error: " + (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()), 0xFFFF5555);
                });
                return null;
            });
        }
    }

    private void setStatus(String msg, int color) {
        statusMessage = msg;
        statusColor = (color & 0xFF000000) == 0 ? (color | 0xFF000000) : color;
        updateWrappedStatus();
        updateBodyViewport();
    }

    private void updateWrappedStatus() {
        if (statusMessage != null && font != null) {
            wrappedStatus = font.split(Component.literal(statusMessage), modalW - 24);
        } else {
            wrappedStatus = null;
        }
    }

    // ── Rendering ────────────────────────────────────────────────────────

    /** Returns the in-game party members who are not the local player. */
    private List<String> otherInGameMembers() {
        List<String> others = new ArrayList<>();
        for (String name : InGamePartyTracker.getInstance().getLastPartyListMembers()) {
            if (name != null && !name.isBlank() && !PlayerUtil.isSelf(name)) {
                others.add(name);
            }
        }
        return others;
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        CompatibilityHelper.drawModalFrame(context, modalX, modalY, modalW, modalH);

        // Title
        context.drawCenteredString(font, Component.literal(partyToEdit != null ? "§b§lEdit Party" : "§b§lCreate Party"), width / 2, layout.titleY(), 0xFFFFFFFF);

        // The status height decides where the body ends, so wrap it before laying out the body
        if (statusMessage != null && wrappedStatus == null && font != null) {
            updateWrappedStatus();
        }
        updateBodyViewport();

        bodyViewport.enableScissor(context, modalX + 1, modalX + modalW - 1);

        // Selection cards
        drawSectionCard(context, "Activity", Row.ACTIVITY);
        drawSectionCard(context, "Role", Row.ROLE);
        drawSectionCard(context, "Region", Row.REGION);
        drawSectionCard(context, "Note", Row.NOTE);

        if (partyToEdit == null) {
            int y = drawSectionCard(context, "Reserved Slots", Row.RESERVED);
            CompatibilityHelper.drawTextWithShadow(context, font, Component.literal(String.valueOf(reservedSlots)), modalX + modalW - 24, y + 13, 0xFFFFFFFF);
        }

        drawSectionCard(context, "Ping LFG Roles", Row.PING);

        // Highlight selected activities
        for (int i = 0; i < activityButtons.size(); i++) {
            activityButtons.get(i).setSelected(selectedActivities.contains(ACTIVITIES[i]));
        }

        // Highlight selected regions
        for (int i = 0; i < regionButtons.size(); i++) {
            regionButtons.get(i).setSelected(selectedRegions.contains(REGIONS[i]));
        }

        // Highlight selected role
        for (int i = 0; i < roleButtons.size(); i++) {
            roleButtons.get(i).setSelected(RoleIconUtil.ROLE_VALUES[i].equals(selectedRole));
        }

        bodyViewport.renderTracked(context, mouseX, mouseY, delta);
        context.disableScissor();
        bodyViewport.drawScrollbar(context, modalX + modalW - 6);

        // Status message
        if (hasWrappedStatus()) {
            int currentY = layout.statusTop(wrappedStatus.size());
            for (FormattedCharSequence line : wrappedStatus) {
                context.drawString(font, line, modalX + (modalW - font.width(line)) / 2, currentY, statusColor, true);
                currentY += 10;
            }
        }

        // Fixed widgets (close, Save)
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        double mouseX = click.x();
        double mouseY = click.y();
        // Click outside modal closes it
        if (mouseX < modalX || mouseX > modalX + modalW || mouseY < modalY || mouseY > modalY + modalH) {
            parent.closeModal();
            return true;
        }
        // Form widgets scrolled under the header or footer are clipped there, so outside the body
        // only the fixed buttons may take the click
        if (!bodyViewport.contains(mouseY)) {
            for (FlatButtonWidget fixed : new FlatButtonWidget[]{closeButton, saveButton}) {
                if (fixed != null && fixed.mouseClicked(click, doubleClick)) {
                    setFocused(fixed);
                    return true;
                }
            }
            setFocused(null);
            return false;
        }
        boolean handled = super.mouseClicked(click, doubleClick);
        if (!handled) {
            setFocused(null);
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return bodyViewport.scroll(verticalAmount) || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (keyInput.isConfirmation()) {
            submit();
            return true;
        }
        return super.keyPressed(keyInput);
    }

    /**
     * Draws a form card at its scrolled position and returns that Y, which the card's contents are placed from.
     */
    private int drawSectionCard(GuiGraphics context, String label, Row row) {
        int y = layout.rowTop(row) - bodyViewport.getOffset();
        int cardH = row.height();
        int cardY = y + 2;
        
        // Card background
        context.fill(modalX + 8, cardY, modalX + modalW - 8, cardY + cardH, UiStyle.CARD_BACKGROUND);

        // Card border
        CompatibilityHelper.drawBorder(context, modalX + 8, cardY, modalW - 16, cardH, UiStyle.BORDER_FAINT);

        // Left accent bar
        context.fill(modalX + 8, cardY + 1, modalX + 10, cardY + cardH - 1, UiStyle.ACCENT_BAR);
        
        // Section label text
        int textOffset = (cardH == 30) ? 11 : 6;
        CompatibilityHelper.drawTextWithShadow(context, font, Component.literal("§7" + label), modalX + 16, cardY + textOffset, 0xFFFFFFFF);
        return y;
    }
}
