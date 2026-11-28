package info.avicia.avoutils.core.gui.config;

/**
 * Geometry for {@link ColorPickerModal}: pure arithmetic with no Minecraft types so layout tests
 * verify that the modal and all of its controls stay in bounds across GUI scales.
 */
record ColorPickerModalLayout(int screenWidth, int screenHeight) {

    static final int SIDE_PAD = 12;
    static final int HEADER_H = 24;
    static final int CLOSE_BUTTON_SIZE = 16;
    static final int PREVIEW_H = 20;
    static final int HUE_H = 10;
    static final int PRESET_COLS = 8;
    static final int PRESET_ROWS = 2;
    static final int PRESET_H = 12;
    static final int PRESET_GAP = 3;
    static final int FOOTER_H = 18;
    static final int FOOTER_BUTTON_W = 54;
    static final int FOOTER_BUTTON_GAP = 6;

    private static final int IDEAL_MODAL_W = 260;
    private static final int MIN_MODAL_W = 200;
    private static final int IDEAL_MODAL_H = 208;
    private static final int MIN_MODAL_H = 176;
    private static final int IDEAL_SB_H = 68;
    private static final int GAP = 6;
    private static final int FOOTER_TOP_GAP = 8;
    private static final int BOTTOM_PAD = 8;

    int modalW() {
        return Math.min(IDEAL_MODAL_W, Math.max(MIN_MODAL_W, screenWidth - 24));
    }

    int modalH() {
        return Math.min(IDEAL_MODAL_H, Math.max(MIN_MODAL_H, screenHeight - 16));
    }

    int modalX() {
        return (screenWidth - modalW()) / 2;
    }

    int modalY() {
        return Math.max(4, (screenHeight - modalH()) / 2);
    }

    int titleY() {
        return modalY() + 8;
    }

    int closeButtonX() {
        return modalX() + modalW() - CLOSE_BUTTON_SIZE - 4;
    }

    int closeButtonY() {
        return modalY() + 4;
    }

    int contentX() {
        return modalX() + SIDE_PAD;
    }

    int contentW() {
        return modalW() - SIDE_PAD * 2;
    }

    int previewY() {
        return modalY() + HEADER_H + GAP;
    }

    int sbY() {
        return previewY() + PREVIEW_H + GAP;
    }

    int sbH() {
        return IDEAL_SB_H - (IDEAL_MODAL_H - modalH());
    }

    int hueY() {
        return sbY() + sbH() + GAP;
    }

    int presetsY() {
        return hueY() + HUE_H + GAP;
    }

    int presetsH() {
        return PRESET_ROWS * PRESET_H + (PRESET_ROWS - 1) * PRESET_GAP;
    }

    int presetCellW() {
        return (contentW() - (PRESET_COLS - 1) * PRESET_GAP) / PRESET_COLS;
    }

    int presetsGridX() {
        int gridW = PRESET_COLS * presetCellW() + (PRESET_COLS - 1) * PRESET_GAP;
        return contentX() + (contentW() - gridW) / 2;
    }

    int presetX(int index) {
        int col = index % PRESET_COLS;
        return presetsGridX() + col * (presetCellW() + PRESET_GAP);
    }

    int presetY(int index) {
        int row = index / PRESET_COLS;
        return presetsY() + row * (PRESET_H + PRESET_GAP);
    }

    int presetIndexAt(double mouseX, double mouseY, int count) {
        for (int i = 0; i < count; i++) {
            int px = presetX(i);
            int py = presetY(i);
            if (mouseX >= px && mouseX < px + presetCellW() && mouseY >= py && mouseY < py + PRESET_H) {
                return i;
            }
        }
        return -1;
    }

    int footerY() {
        return presetsY() + presetsH() + FOOTER_TOP_GAP;
    }

    int footerSwatchX() {
        return contentX();
    }

    int footerSwatchY() {
        return footerY() + 2;
    }

    int hexFieldX() {
        return contentX() + 18;
    }

    int hexFieldY() {
        return footerY() + 1;
    }

    int hexFieldH() {
        return 16;
    }

    int hexFieldW() {
        return Math.min(58, Math.max(40, resetButtonX() - hexFieldX() - 4));
    }

    int doneButtonX() {
        return contentX() + contentW() - FOOTER_BUTTON_W;
    }

    int resetButtonX() {
        return doneButtonX() - FOOTER_BUTTON_GAP - FOOTER_BUTTON_W;
    }

    int contentBottom() {
        return footerY() + FOOTER_H + BOTTOM_PAD;
    }

    boolean inSbBox(double mouseX, double mouseY) {
        return mouseX >= contentX() && mouseX < contentX() + contentW()
                && mouseY >= sbY() && mouseY < sbY() + sbH();
    }

    boolean inHueBar(double mouseX, double mouseY) {
        return mouseX >= contentX() && mouseX < contentX() + contentW()
                && mouseY >= hueY() && mouseY < hueY() + HUE_H;
    }

    boolean inModal(double mouseX, double mouseY) {
        return mouseX >= modalX() && mouseX <= modalX() + modalW()
                && mouseY >= modalY() && mouseY <= modalY() + modalH();
    }
}
