package info.avicia.avoutils.core.gui.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorPickerModalLayoutTest {

    private static final int[] HEIGHTS = {240, 270, 360, 540};
    private static final int[] WIDTHS = {320, 427, 640, 854};

    @Test
    void modalAndSectionsFitInsideEverySupportedScreenSize() {
        for (int width : WIDTHS) {
            for (int height : HEIGHTS) {
                ColorPickerModalLayout layout = new ColorPickerModalLayout(width, height);
                String at = width + "x" + height;

                assertTrue(layout.modalX() >= 0 && layout.modalX() + layout.modalW() <= width,
                        "modal overflows width at " + at);
                assertTrue(layout.modalY() >= 0 && layout.modalY() + layout.modalH() <= height,
                        "modal overflows height at " + at);
                assertTrue(layout.contentBottom() <= layout.modalY() + layout.modalH(),
                        "content overflows modal bottom at " + at);

                assertTrue(layout.modalY() + ColorPickerModalLayout.HEADER_H <= layout.previewY(), at);
                assertTrue(layout.previewY() + ColorPickerModalLayout.PREVIEW_H <= layout.sbY(), at);
                assertTrue(layout.sbH() >= 36, "SB box too small at " + at);
                assertTrue(layout.sbY() + layout.sbH() <= layout.hueY(), at);
                assertTrue(layout.hueY() + ColorPickerModalLayout.HUE_H <= layout.presetsY(), at);
                assertTrue(layout.presetsY() + layout.presetsH() <= layout.footerY(), at);

                assertTrue(layout.footerSwatchX() + 14 < layout.hexFieldX(), at);
                assertTrue(layout.hexFieldX() + layout.hexFieldW() <= layout.resetButtonX() - 2, at);
                assertTrue(layout.resetButtonX() + ColorPickerModalLayout.FOOTER_BUTTON_W <= layout.doneButtonX(), at);
                assertTrue(layout.doneButtonX() + ColorPickerModalLayout.FOOTER_BUTTON_W <= layout.contentX() + layout.contentW(), at);
            }
        }
    }

    @Test
    void presetGridHitsEverySwatchAndStaysInBounds() {
        ColorPickerModalLayout layout = new ColorPickerModalLayout(640, 360);
        int count = ColorPickerModal.PRESETS.length;

        for (int i = 0; i < count; i++) {
            int px = layout.presetX(i);
            int py = layout.presetY(i);
            assertTrue(px >= layout.contentX() && px + layout.presetCellW() <= layout.contentX() + layout.contentW());
            assertTrue(py >= layout.presetsY() && py + ColorPickerModalLayout.PRESET_H <= layout.presetsY() + layout.presetsH());
            assertEquals(i, layout.presetIndexAt(px + layout.presetCellW() / 2.0, py + ColorPickerModalLayout.PRESET_H / 2.0, count));
        }

        assertEquals(-1, layout.presetIndexAt(layout.modalX() - 5, layout.presetsY(), count));
    }
}
