package com.irtrackstudio.adapters.gui;

import com.irtrackstudio.adapters.graphics.ForgeGraphicsContext;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.GuiKey;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiWidget;
import irstudio.core.adapters.gui.IScreen;
import irstudio.core.adapters.gui.IScreenHost;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Native Forge 1.12.2 {@link GuiScreen} bridge delegating lifecycle and input events to an {@link IScreen}.
 */
public final class ForgeScreenBridge extends GuiScreen implements IScreenHost {
    private static final int MOD_SHIFT = 1;
    private static final int MOD_CTRL = 2;
    private static final int MOD_ALT = 4;

    private final IScreen delegate;
    private final ForgeGraphicsContext graphicsContext = new ForgeGraphicsContext();
    private final List<ForgeButton> buttons = new ArrayList<ForgeButton>();
    private final List<ForgeEditBox> editBoxes = new ArrayList<ForgeEditBox>();

    private int activeMouseButton = -1;
    private double lastDragX = 0.0;
    private double lastDragY = 0.0;
    private char currentEventChar = 0;

    public ForgeScreenBridge(IScreen delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public IScreen delegate() {
        return delegate;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return delegate.isPauseScreen();
    }

    @Override
    public void initGui() {
        super.initGui();
        buttons.clear();
        editBoxes.clear();
        activeMouseButton = -1;
        Keyboard.enableRepeatEvents(true);
        delegate.init(this, this.width, this.height);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        for (int i = 0; i < editBoxes.size(); i++) {
            editBoxes.get(i).tick();
        }
    }

    private double toGuiMouseX(int rawX) {
        return rawX * (double) this.width / Math.max(1, this.mc.displayWidth);
    }

    private double toGuiMouseY(int rawY) {
        return this.height - rawY * (double) this.height / Math.max(1, this.mc.displayHeight) - 1.0;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (activeMouseButton != -1 && Mouse.isCreated() && Mouse.isButtonDown(activeMouseButton)) {
            double liveX = toGuiMouseX(Mouse.getX());
            double liveY = toGuiMouseY(Mouse.getY());
            double dx = liveX - lastDragX;
            double dy = liveY - lastDragY;
            if (dx != 0.0 || dy != 0.0) {
                lastDragX = liveX;
                lastDragY = liveY;
                delegate.mouseDragged(liveX, liveY, activeMouseButton, dx, dy);
            }
        }
        try {
            delegate.render(graphicsContext, mouseX, mouseY, partialTicks);
        } finally {
            graphicsContext.endFrame();
        }
    }

    @Override
    public void handleKeyboardInput() throws IOException {
        int lwjglKey = Keyboard.getEventKey();
        char ch = Keyboard.getEventCharacter();
        boolean pressed = Keyboard.getEventKeyState();
        int mods = currentModifiers();
        int glfwKey = lwjglToGlfwKey(lwjglKey);

        if (pressed || (lwjglKey == 0 && ch >= ' ')) {
            this.mc.dispatchKeypresses();
            if (lwjglKey != 0) {
                currentEventChar = ch;
                boolean handled = delegate.keyPressed(glfwKey, lwjglKey, mods);
                if (glfwKey == GuiKey.KEY_ESCAPE && !handled && this.mc.currentScreen == this) {
                    delegate.onClose();
                }
            }
            if (ch >= 32 && ch != 127 && !GuiScreen.isCtrlKeyDown()) {
                delegate.charTyped(ch, mods);
            }
        } else if (lwjglKey != 0) {
            delegate.keyReleased(glfwKey, lwjglKey, mods);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        double mouseX = toGuiMouseX(Mouse.getEventX());
        double mouseY = toGuiMouseY(Mouse.getEventY());

        int dWheel = Mouse.getEventDWheel();
        if (dWheel != 0) {
            delegate.mouseScrolled(mouseX, mouseY, 0.0, dWheel / 120.0);
        }

        int btn = Mouse.getEventButton();
        if (btn != -1) {
            if (Mouse.getEventButtonState()) {
                activeMouseButton = btn;
                lastDragX = mouseX;
                lastDragY = mouseY;
                delegate.mouseClicked(mouseX, mouseY, btn);
            } else {
                if (btn == activeMouseButton) {
                    double dx = mouseX - lastDragX;
                    double dy = mouseY - lastDragY;
                    if (dx != 0.0 || dy != 0.0) {
                        lastDragX = mouseX;
                        lastDragY = mouseY;
                        delegate.mouseDragged(mouseX, mouseY, btn, dx, dy);
                    }
                    activeMouseButton = -1;
                }
                delegate.mouseReleased(mouseX, mouseY, btn);
            }
        }
    }

    @Override
    public void onGuiClosed() {
        activeMouseButton = -1;
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
        delegate.removed();
    }

    // --- IScreenHost ---
    @Override
    public IFont font() {
        return ForgeFont.wrap(this.fontRenderer);
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    @Override
    public void setSize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    @Override
    public <T extends IGuiWidget> T addRenderableWidget(T widget) {
        if (widget instanceof ForgeButton) {
            buttons.add((ForgeButton) widget);
            return widget;
        }
        if (widget instanceof ForgeEditBox) {
            editBoxes.add((ForgeEditBox) widget);
            return widget;
        }
        throw new IllegalArgumentException("Unsupported IGuiWidget implementation: " + widget.getClass().getName());
    }

    @Override
    public void renderWidgets(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        if (gg != null) {
            gg.flush();
        }
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).render(this.mc, mouseX, mouseY, partialTick);
        }
        for (int i = 0; i < editBoxes.size(); i++) {
            editBoxes.get(i).render();
        }
    }

    @Override
    public boolean superMouseClicked(double mouseX, double mouseY, int button) {
        int mx = (int) Math.round(mouseX);
        int my = (int) Math.round(mouseY);
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).handleMouseClick(this.mc, mx, my, button)) {
                return true;
            }
        }
        boolean anyFocused = false;
        for (int i = 0; i < editBoxes.size(); i++) {
            if (editBoxes.get(i).handleMouseClick(mx, my, button)) {
                anyFocused = true;
            }
        }
        return anyFocused;
    }

    @Override
    public boolean superMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return false;
    }

    @Override
    public boolean superMouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public boolean superMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return false;
    }

    @Override
    public boolean superKeyPressed(int keyCode, int scanCode, int modifiers) {
        boolean handled = false;
        boolean ctrlChord = GuiScreen.isCtrlKeyDown() && (
                scanCode == Keyboard.KEY_A
                        || scanCode == Keyboard.KEY_C
                        || scanCode == Keyboard.KEY_V
                        || scanCode == Keyboard.KEY_X
        );
        boolean controlKey = scanCode == Keyboard.KEY_BACK
                || scanCode == Keyboard.KEY_DELETE
                || scanCode == Keyboard.KEY_LEFT
                || scanCode == Keyboard.KEY_RIGHT
                || scanCode == Keyboard.KEY_HOME
                || scanCode == Keyboard.KEY_END
                || scanCode == Keyboard.KEY_RETURN
                || scanCode == Keyboard.KEY_NUMPADENTER;
        if (controlKey || ctrlChord) {
            for (int i = 0; i < editBoxes.size(); i++) {
                if (editBoxes.get(i).handleKeyTyped(currentEventChar, scanCode)) {
                    handled = true;
                }
            }
        }
        return handled;
    }

    @Override
    public boolean superKeyReleased(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    @Override
    public boolean superCharTyped(char codePoint, int modifiers) {
        boolean handled = false;
        for (int i = 0; i < editBoxes.size(); i++) {
            if (editBoxes.get(i).handleKeyTyped(codePoint, 0)) {
                handled = true;
            }
        }
        return handled;
    }

    @Override
    public void close() {
        this.mc.displayGuiScreen(null);
        if (this.mc.currentScreen == null) {
            this.mc.setIngameFocus();
        }
    }

    @Override
    public void resize(int width, int height) {
        this.setWorldAndResolution(this.mc, width, height);
    }

    private static int currentModifiers() {
        int mods = 0;
        if (GuiScreen.isShiftKeyDown()) {
            mods |= MOD_SHIFT;
        }
        if (GuiScreen.isCtrlKeyDown()) {
            mods |= MOD_CTRL;
        }
        if (GuiScreen.isAltKeyDown()) {
            mods |= MOD_ALT;
        }
        return mods;
    }

    private static int lwjglToGlfwKey(int key) {
        switch (key) {
            case Keyboard.KEY_SPACE: return GuiKey.KEY_SPACE;
            case Keyboard.KEY_0: return GuiKey.KEY_0;
            case Keyboard.KEY_1: return GuiKey.KEY_1;
            case Keyboard.KEY_2: return GuiKey.KEY_2;
            case Keyboard.KEY_3: return GuiKey.KEY_3;
            case Keyboard.KEY_4: return GuiKey.KEY_4;
            case Keyboard.KEY_5: return GuiKey.KEY_5;
            case Keyboard.KEY_6: return GuiKey.KEY_6;
            case Keyboard.KEY_7: return GuiKey.KEY_7;
            case Keyboard.KEY_8: return GuiKey.KEY_8;
            case Keyboard.KEY_9: return GuiKey.KEY_9;

            case Keyboard.KEY_A: return GuiKey.KEY_A;
            case Keyboard.KEY_B: return GuiKey.KEY_B;
            case Keyboard.KEY_C: return GuiKey.KEY_C;
            case Keyboard.KEY_D: return GuiKey.KEY_D;
            case Keyboard.KEY_E: return GuiKey.KEY_E;
            case Keyboard.KEY_F: return GuiKey.KEY_F;
            case Keyboard.KEY_G: return GuiKey.KEY_G;
            case Keyboard.KEY_H: return GuiKey.KEY_H;
            case Keyboard.KEY_I: return GuiKey.KEY_I;
            case Keyboard.KEY_J: return GuiKey.KEY_J;
            case Keyboard.KEY_K: return GuiKey.KEY_K;
            case Keyboard.KEY_L: return GuiKey.KEY_L;
            case Keyboard.KEY_M: return GuiKey.KEY_M;
            case Keyboard.KEY_N: return GuiKey.KEY_N;
            case Keyboard.KEY_O: return GuiKey.KEY_O;
            case Keyboard.KEY_P: return GuiKey.KEY_P;
            case Keyboard.KEY_Q: return GuiKey.KEY_Q;
            case Keyboard.KEY_R: return GuiKey.KEY_R;
            case Keyboard.KEY_S: return GuiKey.KEY_S;
            case Keyboard.KEY_T: return GuiKey.KEY_T;
            case Keyboard.KEY_U: return GuiKey.KEY_U;
            case Keyboard.KEY_V: return GuiKey.KEY_V;
            case Keyboard.KEY_W: return GuiKey.KEY_W;
            case Keyboard.KEY_X: return GuiKey.KEY_X;
            case Keyboard.KEY_Y: return GuiKey.KEY_Y;
            case Keyboard.KEY_Z: return GuiKey.KEY_Z;

            case Keyboard.KEY_ESCAPE: return GuiKey.KEY_ESCAPE;
            case Keyboard.KEY_RETURN: return GuiKey.KEY_ENTER;
            case Keyboard.KEY_TAB: return GuiKey.KEY_TAB;
            case Keyboard.KEY_BACK: return GuiKey.KEY_BACKSPACE;
            case Keyboard.KEY_DELETE: return GuiKey.KEY_DELETE;
            case Keyboard.KEY_RIGHT: return GuiKey.KEY_RIGHT;
            case Keyboard.KEY_LEFT: return GuiKey.KEY_LEFT;
            case Keyboard.KEY_DOWN: return GuiKey.KEY_DOWN;
            case Keyboard.KEY_UP: return GuiKey.KEY_UP;
            case Keyboard.KEY_HOME: return GuiKey.KEY_HOME;

            case Keyboard.KEY_NUMPAD0: return GuiKey.KEY_KP_0;
            case Keyboard.KEY_NUMPADENTER: return GuiKey.KEY_KP_ENTER;
            default: return key;
        }
    }
}
