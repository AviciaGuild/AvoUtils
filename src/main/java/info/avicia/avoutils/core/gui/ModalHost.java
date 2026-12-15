package info.avicia.avoutils.core.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;

/**
 * Hosts a single active {@link ModalOverlay} screen on top of a parent screen, handling resize,
 * background dimming, rendering, and input forwarding consistently across screens.
 */
public final class ModalHost {

    private Screen activeModal;

    public boolean isOpen() {
        return activeModal != null;
    }

    public Screen active() {
        return activeModal;
    }

    public void open(Screen modal, Minecraft client, int width, int height) {
        close();
        if (modal instanceof ModalOverlay overlay) {
            overlay.initModal(client, width, height);
        }
        this.activeModal = modal;
    }

    public void close() {
        if (activeModal != null) {
            // A text field left focused would keep the game's text input switched on
            activeModal.clearFocus();
        }
        if (activeModal instanceof ModalOverlay overlay) {
            overlay.onCloseModal();
        }
        this.activeModal = null;
    }

    public void resize(Minecraft client, int width, int height) {
        if (activeModal instanceof ModalOverlay overlay) {
            overlay.initModal(client, width, height);
        }
    }

    public void render(GuiGraphicsExtractor context, int width, int height) {
        if (activeModal != null) {
            context.fill(0, 0, width, height, UiStyle.MODAL_OVERLAY);
            activeModal.extractRenderState(context);
        }
    }

    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        return activeModal != null && activeModal.mouseClicked(click, doubleClick);
    }

    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        return activeModal != null && activeModal.mouseDragged(click, deltaX, deltaY);
    }

    public boolean mouseReleased(MouseButtonEvent click) {
        return activeModal != null && activeModal.mouseReleased(click);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return activeModal != null && activeModal.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    public boolean keyPressed(KeyEvent keyInput) {
        return activeModal != null && activeModal.keyPressed(keyInput);
    }

    public boolean charTyped(CharacterEvent charInput) {
        return activeModal != null && activeModal.charTyped(charInput);
    }

    public boolean preeditUpdated(PreeditEvent preedit) {
        return activeModal != null && activeModal.preeditUpdated(preedit);
    }

    /** True while a text field of the modal is being typed in. */
    public boolean isInputCaptured() {
        return activeModal != null && activeModal.isInputCaptured();
    }
}
