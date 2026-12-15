package info.avicia.avoutils.core.gui;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Standardized flat text field shared across AvoUtils screens and modals.
 *
 * Wraps Minecraft's borderless {@link EditBox} inside AvoUtils' flat dark chrome so every text
 * input shares identical visuals (recessed background, focus/hover/invalid border states, dimmed
 * disabled appearance, optional fixed prefix) and full native editing UX (arrow keys, click-to-place
 * cursor, drag/Shift selection, word selection, clipboard, Delete, Home/End, horizontal scrolling,
 * and standard caret blinking).
 */
public class FlatTextFieldWidget extends AbstractWidget {

    private static final int PAD_LEFT = 4;
    private static final int PAD_RIGHT = 4;
    private static final int TEXT_LINE_HEIGHT = 9;

    private final Font font;
    private final InnerEditBox inner;

    private String prefix = "";
    private Predicate<String> validator;
    private UnaryOperator<String> inputTransform;
    private Consumer<String> onChanged;
    private Runnable onConfirm;
    private Runnable onCancel;
    private boolean selectAllOnFocus;
    private boolean suppressResponder;

    public FlatTextFieldWidget(Font font, int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
        this.font = font;
        this.inner = new InnerEditBox(font, x + PAD_LEFT, textY(y, height), Math.max(4, width - PAD_LEFT - PAD_RIGHT),
                TEXT_LINE_HEIGHT, message);
        this.inner.setBordered(false);
        this.inner.setTextShadow(true);
        this.inner.setTextColor(UiStyle.TEXT_INPUT);
        this.inner.setTextColorUneditable(UiStyle.TEXT_DISABLED);
        this.inner.setResponder(value -> {
            if (!suppressResponder && onChanged != null) {
                onChanged.accept(value);
            }
        });
    }

    public FlatTextFieldWidget withPrefix(String prefix) {
        this.prefix = prefix != null ? prefix : "";
        syncInnerBounds();
        return this;
    }

    public FlatTextFieldWidget withHint(Component hint) {
        this.inner.setHint(hint);
        return this;
    }

    public FlatTextFieldWidget withMaxLength(int maxLength) {
        this.inner.setMaxLength(maxLength);
        return this;
    }

    public FlatTextFieldWidget withValidator(Predicate<String> validator) {
        this.validator = validator;
        return this;
    }

    /** Transforms typed or pasted chunks before insertion (e.g. stripping {@code #} and uppercasing hex). */
    public FlatTextFieldWidget withInputTransform(UnaryOperator<String> transform) {
        this.inputTransform = transform;
        return this;
    }

    public FlatTextFieldWidget withResponder(Consumer<String> onChanged) {
        this.onChanged = onChanged;
        return this;
    }

    public FlatTextFieldWidget withOnConfirm(Runnable onConfirm) {
        this.onConfirm = onConfirm;
        return this;
    }

    public FlatTextFieldWidget withOnCancel(Runnable onCancel) {
        this.onCancel = onCancel;
        return this;
    }

    /** Selects the entire value on initial click when gaining focus, for quick overwrite. */
    public FlatTextFieldWidget withSelectAllOnFocus(boolean selectAllOnFocus) {
        this.selectAllOnFocus = selectAllOnFocus;
        return this;
    }

    public String getValue() {
        return inner.getValue();
    }

    public void setValue(String value) {
        inner.setValue(value != null ? value : "");
    }

    /** Sets the value without invoking {@code onChanged}. */
    public void setValueSilent(String value) {
        suppressResponder = true;
        try {
            inner.setValue(value != null ? value : "");
        } finally {
            suppressResponder = false;
        }
    }

    public void insertText(String text) {
        inner.insertText(text);
    }

    public boolean isValid() {
        return validator == null || validator.test(inner.getValue());
    }

    public void selectAll() {
        inner.moveCursorToEnd(false);
        inner.setHighlightPos(0);
    }

    @Override
    public void setX(int x) {
        super.setX(x);
        syncInnerBounds();
    }

    @Override
    public void setY(int y) {
        super.setY(y);
        syncInnerBounds();
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        syncInnerBounds();
    }

    @Override
    public void setHeight(int height) {
        super.setHeight(height);
        syncInnerBounds();
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        inner.setFocused(focused);
        if (!focused) {
            inner.setHighlightPos(inner.getCursorPosition());
        }
    }

    @Override
    public void playDownSound(SoundManager handler) {
        // Text fields don't play button click sounds, matching vanilla EditBox
    }

    @Override
    public void onClick(MouseButtonEvent click, boolean doubleClick) {
        syncInnerBounds();
        syncActiveState();
        boolean wasFocused = isFocused();
        setFocused(true);
        if (!wasFocused && selectAllOnFocus && !inner.getValue().isEmpty()) {
            selectAll();
            return;
        }
        inner.onClick(clampToInner(click), doubleClick);
    }

    @Override
    protected void onDrag(MouseButtonEvent click, double deltaX, double deltaY) {
        if (!this.active || !isFocused()) {
            return;
        }
        syncInnerBounds();
        inner.dragTo(clampToInner(click));
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        syncActiveState();
        if (!this.active || !this.visible || !isFocused()) {
            return false;
        }
        if (keyInput.isEscape() && onCancel != null) {
            onCancel.run();
            return true;
        }
        if (keyInput.isConfirmation() && onConfirm != null) {
            onConfirm.run();
            return true;
        }
        return inner.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent charInput) {
        syncActiveState();
        if (!this.active || !this.visible || !isFocused()) {
            return false;
        }
        return inner.charTyped(charInput);
    }

    /** Text still being composed with an input method (IME), or null once it's done; the game draws it by the caret. */
    @Override
    public boolean preeditUpdated(PreeditEvent preedit) {
        if (!this.active || !this.visible || !isFocused()) {
            return false;
        }
        return inner.preeditUpdated(preedit);
    }

    /** While it is being typed in, keys like space and the arrows are the field's, not the game's keyboard navigation. */
    @Override
    public boolean capturesInput() {
        return this.active && this.visible && isFocused() && inner.capturesInput();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor context) {
        syncInnerBounds();
        syncActiveState();

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        boolean dimmed = !this.active;
        boolean focused = !dimmed && isFocused();
        boolean hovered = !dimmed && isHovered();

        int bgColor = dimmed
                ? UiStyle.INPUT_BACKGROUND_DISABLED
                : (focused ? UiStyle.INPUT_BACKGROUND_FOCUSED : UiStyle.INPUT_BACKGROUND);
        int borderColor;
        if (dimmed) {
            borderColor = UiStyle.BORDER_DISABLED;
        } else if (!isValid()) {
            borderColor = UiStyle.ACCENT_RED;
        } else if (focused || hovered) {
            borderColor = UiStyle.ACCENT_BLUE;
        } else {
            borderColor = UiStyle.BORDER_FAINT;
        }

        context.fill(x, y, x + w, y + h, bgColor);
        CompatibilityHelper.drawBorder(context, x, y, w, h, borderColor);

        if (!prefix.isEmpty() && font != null) {
            int prefixColor = dimmed ? UiStyle.TEXT_DISABLED : (focused ? UiStyle.TEXT_WHITE : UiStyle.TEXT_MUTED);
            CompatibilityHelper.drawTextWithShadow(context, font, Component.literal(prefix),
                    x + PAD_LEFT, inner.getY(), prefixColor);
        }

        inner.extractRenderState(context);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        inner.updateWidgetNarration(builder);
    }

    private void syncInnerBounds() {
        if (inner == null) {
            return;
        }
        int prefixW = (prefix.isEmpty() || font == null) ? 0 : font.width(prefix);
        inner.setX(getX() + PAD_LEFT + prefixW);
        inner.setY(textY(getY(), getHeight()));
        inner.setWidth(Math.max(4, getWidth() - PAD_LEFT - prefixW - PAD_RIGHT));
        inner.setHeight(TEXT_LINE_HEIGHT);
    }

    private void syncActiveState() {
        inner.active = this.active;
        inner.setEditable(this.active);
        inner.setTextColor(this.active ? (isFocused() ? UiStyle.TEXT_WHITE : UiStyle.TEXT_INPUT) : UiStyle.TEXT_DISABLED);
        if (!this.active && isFocused()) {
            setFocused(false);
        }
    }

    private MouseButtonEvent clampToInner(MouseButtonEvent click) {
        double minX = inner.getX();
        double maxX = inner.getX() + Math.max(0, inner.getWidth() - 1);
        double clampedX = Math.max(minX, Math.min(maxX, click.x()));
        double clampedY = inner.getY() + 2;
        return new MouseButtonEvent(clampedX, clampedY, click.buttonInfo());
    }

    private static int textY(int y, int height) {
        return y + Math.max(1, (height - 8) / 2);
    }

    private final class InnerEditBox extends EditBox {
        InnerEditBox(Font font, int x, int y, int width, int height, Component message) {
            super(font, x, y, width, height, message);
        }

        @Override
        public void insertText(String text) {
            String transformed = (inputTransform != null && text != null) ? inputTransform.apply(text) : text;
            if (transformed != null) {
                super.insertText(transformed);
            }
        }

        void dragTo(MouseButtonEvent click) {
            super.onDrag(click, 0.0, 0.0);
        }
    }
}
