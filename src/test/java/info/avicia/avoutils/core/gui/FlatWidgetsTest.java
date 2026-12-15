package info.avicia.avoutils.core.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDLKeycode;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The Flat widgets rely on AbstractWidget's mouse handling. A click that passes its checks also plays a
 * sound, which needs a running game, so these tests call onClick directly for accepted clicks.
 */
class FlatWidgetsTest {

    private MockedStatic<Minecraft> minecraft;
    private Minecraft client;

    /** A text field tells the game when to start and stop accepting typed text, so it needs a game to tell. */
    @BeforeEach
    void startClient() {
        client = mock(Minecraft.class);
        minecraft = mockStatic(Minecraft.class);
        minecraft.when(Minecraft::getInstance).thenReturn(client);
    }

    @AfterEach
    void stopClient() {
        minecraft.close();
    }

    @Test
    void buttonRunsItsActionOnClick() {
        int[] presses = {0};
        FlatButtonWidget button = new FlatButtonWidget(0, 0, 80, 20, Component.literal("Go"), () -> presses[0]++);

        button.onClick(leftClick(10, 10), false);

        assertEquals(1, presses[0]);
    }

    @Test
    void toggleFlipsAndReportsOnClick() {
        List<Boolean> changes = new ArrayList<>();
        FlatToggleWidget toggle = new FlatToggleWidget(0, 0, 30, 16, false, changes::add);

        toggle.onClick(leftClick(5, 5), false);
        assertTrue(toggle.isChecked());
        toggle.onClick(leftClick(5, 5), false);
        assertFalse(toggle.isChecked());

        assertEquals(List.of(true, false), changes);
    }

    @Test
    void clicksThatMissUseAnotherButtonOrHitADisabledWidgetAreIgnored() {
        FlatToggleWidget toggle = new FlatToggleWidget(10, 10, 30, 16, false, null);

        assertFalse(toggle.mouseClicked(leftClick(5, 5), false), "outside the widget");
        assertFalse(toggle.mouseClicked(click(20, 15, InputConstants.MOUSE_BUTTON_RIGHT), false), "right button");
        toggle.active = false;
        assertFalse(toggle.mouseClicked(leftClick(20, 15), false), "disabled");

        assertFalse(toggle.isChecked());
    }

    @Test
    void sliderFollowsTheMouseFromClickUntilRelease() {
        List<Integer> values = new ArrayList<>();
        FlatSliderWidget slider = new FlatSliderWidget(100, 0, 100, 10, 0, 100, 50, values::add);

        slider.onClick(leftClick(125, 5), false);
        assertEquals(25, slider.getValue());

        assertTrue(slider.mouseDragged(leftClick(190, 5), 65, 0));
        assertEquals(90, slider.getValue());
        slider.mouseDragged(leftClick(400, 5), 210, 0); // past the end
        assertEquals(100, slider.getValue());

        assertTrue(slider.mouseReleased(leftClick(400, 5)));
        slider.mouseDragged(leftClick(110, 5), -290, 0); // no longer dragging
        assertEquals(100, slider.getValue());

        assertEquals(List.of(25, 90, 100), values);
    }

    @Test
    void sliderIgnoresOtherMouseButtons() {
        FlatSliderWidget slider = new FlatSliderWidget(100, 0, 100, 10, 0, 100, 50, null);
        slider.onClick(leftClick(150, 5), false);

        MouseButtonEvent rightDrag = click(170, 5, InputConstants.MOUSE_BUTTON_RIGHT);
        assertFalse(slider.mouseDragged(rightDrag, 20, 0));
        assertFalse(slider.mouseReleased(rightDrag), "a right release doesn't end a left drag");
        assertEquals(50, slider.getValue());

        slider.mouseDragged(leftClick(170, 5), 20, 0);
        assertEquals(70, slider.getValue());
    }

    @Test
    void sliderArrowKeysStepOnlyWhenFocused() {
        FlatSliderWidget slider = new FlatSliderWidget(0, 0, 100, 10, 0, 100, 50, null);
        assertFalse(slider.keyPressed(key(InputConstants.KEY_RIGHT)));

        slider.setFocused(true);
        assertTrue(slider.keyPressed(key(InputConstants.KEY_RIGHT)));
        assertEquals(55, slider.getValue());
        assertTrue(slider.keyPressed(key(InputConstants.KEY_DOWN)));
        assertEquals(50, slider.getValue());
    }

    @Test
    void textFieldSupportsNativeCursorMovementValidationAndCallbacks() {
        Font font = stubFont();
        List<String> changes = new ArrayList<>();
        int[] confirms = {0};
        int[] cancels = {0};

        FlatTextFieldWidget field = new FlatTextFieldWidget(font, 10, 10, 120, 16, Component.literal("Test"))
                .withMaxLength(20)
                .withValidator(s -> s.length() >= 3)
                .withResponder(changes::add)
                .withOnConfirm(() -> confirms[0]++)
                .withOnCancel(() -> cancels[0]++);

        field.onClick(leftClick(20, 15), false);
        assertTrue(field.isFocused());

        for (char c : "ab".toCharArray()) {
            assertTrue(field.charTyped(new CharacterEvent(c)));
        }
        assertEquals("ab", field.getValue());
        assertFalse(field.isValid());

        // Move cursor left and insert in the middle
        assertTrue(field.keyPressed(key(InputConstants.KEY_LEFT)));
        assertTrue(field.charTyped(new CharacterEvent('X')));
        assertEquals("aXb", field.getValue());
        assertTrue(field.isValid());

        // Delete removes character ahead of cursor ('b')
        assertTrue(field.keyPressed(key(InputConstants.KEY_DELETE)));
        assertEquals("aX", field.getValue());

        // Enter & Escape callbacks
        assertTrue(field.keyPressed(key(InputConstants.KEY_RETURN)));
        assertTrue(field.keyPressed(key(InputConstants.KEY_ESCAPE)));
        assertEquals(1, confirms[0]);
        assertEquals(1, cancels[0]);

        // setValueSilent does not fire responder
        int beforeSilent = changes.size();
        field.setValueSilent("quiet");
        assertEquals("quiet", field.getValue());
        assertEquals(beforeSilent, changes.size());

        // Disabled field rejects input
        field.active = false;
        assertFalse(field.charTyped(new CharacterEvent('z')));
        assertEquals("quiet", field.getValue());
    }

    @Test
    void textFieldTakesTheKeyboardOnlyWhileFocused() {
        FlatTextFieldWidget field = new FlatTextFieldWidget(stubFont(), 10, 10, 120, 16, Component.literal("Test"));
        verify(client, never()).onTextInputFocusChange(any(), anyBoolean());
        assertFalse(field.capturesInput());

        field.onClick(leftClick(20, 15), false);
        verify(client).onTextInputFocusChange(any(), eq(true));
        assertTrue(field.capturesInput(), "space and the arrow keys are text editing, not keyboard navigation");

        field.setFocused(false);
        verify(client).onTextInputFocusChange(any(), eq(false));
        assertFalse(field.capturesInput());
    }

    @Test
    void textFieldShowsTextBeingComposedOnlyWhileFocused() {
        FlatTextFieldWidget field = new FlatTextFieldWidget(stubFont(), 10, 10, 120, 16, Component.literal("Test"));
        PreeditEvent composing = new PreeditEvent("ni", 2, List.of("ni"), 0);
        assertFalse(field.preeditUpdated(composing));

        field.onClick(leftClick(20, 15), false);
        assertTrue(field.preeditUpdated(composing));
        assertTrue(field.preeditUpdated(null), "composition finished");
    }

    @Test
    void colorWidgetHandlesHexTypingPasteResetAndSwatchPicker() {
        Font font = stubFont();
        List<Integer> changes = new ArrayList<>();
        int[] pickerOpens = {0};
        FlatColorWidget color = new FlatColorWidget(font, 100, 10, 0x55FFFF, 0x55FFFF,
                changes::add, () -> pickerOpens[0]++);

        // Swatch opens picker
        color.onClick(leftClick(color.swatchX() + 4, 15), false);
        assertEquals(1, pickerOpens[0]);

        // Clicking hex box focuses and selects all so typing replaces cleanly
        color.onClick(leftClick(105, 15), false);
        assertTrue(color.isEditing());
        assertTrue(color.capturesInput());
        for (char c : "55ff55".toCharArray()) {
            assertTrue(color.charTyped(new CharacterEvent(c)));
        }
        assertEquals(0x55FF55, color.getRgb());
        assertEquals(List.of(0x55FF55), changes);

        // Partial edit cancelled by Escape restores valid colour
        assertTrue(color.keyPressed(key(InputConstants.KEY_BACKSPACE)));
        assertEquals("55FF5", color.getEditBuffer());
        assertTrue(color.keyPressed(key(InputConstants.KEY_ESCAPE)));
        assertFalse(color.isEditing());
        assertFalse(color.capturesInput());
        assertEquals(0x55FF55, color.getRgb());
        assertEquals("55FF55", color.getEditBuffer());

        // Pasting '#ff55ff' strips '#' and uppercases into valid RGB
        color.onClick(leftClick(105, 15), false);
        color.insertHexText("#ff55ff");
        assertEquals(0xFF55FF, color.getRgb());

        // Reset button restores default; clicking again when already default is a no-op
        color.onClick(leftClick(color.resetX() + 4, 15), false);
        assertEquals(0x55FFFF, color.getRgb());
        color.onClick(leftClick(color.resetX() + 4, 15), false);
        assertEquals(List.of(0x55FF55, 0xFF55FF, 0x55FFFF), changes);

        // Disabled widget ignores clicks and keystrokes
        color.active = false;
        assertFalse(color.mouseClicked(leftClick(color.swatchX() + 4, 15), false));
        assertEquals(1, pickerOpens[0]);
    }

    private static Font stubFont() {
        Font font = mock(Font.class);
        when(font.width(anyString())).thenAnswer(inv -> ((String) inv.getArgument(0)).length() * 6);
        when(font.plainSubstrByWidth(anyString(), anyInt())).thenAnswer(inv -> {
            String s = inv.getArgument(0);
            int maxChars = Math.max(0, (Integer) inv.getArgument(1) / 6);
            return s.substring(0, Math.min(s.length(), maxChars));
        });
        when(font.plainSubstrByWidth(anyString(), anyInt(), anyBoolean())).thenAnswer(inv -> {
            String s = inv.getArgument(0);
            int maxChars = Math.max(0, (Integer) inv.getArgument(1) / 6);
            boolean reverse = inv.getArgument(2);
            if (s.length() <= maxChars) return s;
            return reverse ? s.substring(s.length() - maxChars) : s.substring(0, maxChars);
        });
        return font;
    }

    private static MouseButtonEvent leftClick(double x, double y) {
        return click(x, y, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static MouseButtonEvent click(double x, double y, int button) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
    }

    /** A key press as the game reports it: the physical key, and the key code of what that key types or does. */
    private static KeyEvent key(int key) {
        return new KeyEvent(key, keycode(key), 0, false);
    }

    private static int keycode(int key) {
        return switch (key) {
            case InputConstants.KEY_BACKSPACE -> SDLKeycode.SDLK_BACKSPACE;
            case InputConstants.KEY_DELETE -> SDLKeycode.SDLK_DELETE;
            case InputConstants.KEY_RETURN -> SDLKeycode.SDLK_RETURN;
            case InputConstants.KEY_ESCAPE -> SDLKeycode.SDLK_ESCAPE;
            // A key that types nothing, like an arrow: its key code is the physical key with this bit set
            default -> key | SDLKeycode.SDLK_SCANCODE_MASK;
        };
    }
}

