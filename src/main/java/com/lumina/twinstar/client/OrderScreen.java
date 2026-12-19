package com.lumina.twinstar.client;

import com.lumina.corelib.util.AmountText;
import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.implementations.AESubScreen;
import com.lumina.twinstar.client.ui.BackArrow;
import com.lumina.twinstar.client.ui.PixelIcon;
import com.lumina.twinstar.client.hover.KeyHit;
import com.lumina.twinstar.client.hover.KeyHover;
import com.lumina.twinstar.client.ui.PlanUI;
import com.lumina.twinstar.client.ui.UiKit;
import com.lumina.twinstar.client.ui.UiKit.PixelButton;
import com.lumina.twinstar.client.ui.UiKit.PixelSwitch;
import com.lumina.twinstar.order.OrderMenu;
import com.lumina.corelib.util.AmountParser;
import com.lumina.corelib.util.BigAmountFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The twin-star order screen: header with the rotating twin star, the item card (what the network has of it), the amount (any size
 * up to the order limit; ± buttons as AE2's, shift or ctrl for 1 16 32 64), the order options, and "original screen" / "plan →".
 * Drawn with {@link UiKit} (1.20.1 has no LDLib2); the layout is the 1.21 one, in pixels from the panel's corner.
 */
public class OrderScreen extends AbstractContainerScreen<OrderMenu> implements KeyHover {
    public static final int WIDTH = 178, HEIGHT = 240;
    /** the text last asked about, the text seen last tick and for how long it has stayed, the +/- result taken in */
    private String sentText = null;
    private String lastSeen = "";
    private int idleTicks;
    private int appliedStep;
    private static final int CHECK_DELAY_TICKS = 4;
    private static final int BAD = 0xFFFF7474, BUSY = 0xFFF0B060, GOOD = 0xFF78E296, DIM = 0xFF8C8CA2, TEXT = 0xFFDEDEEA;
    private static final long[] STEPS_1000 = {1, 10, 100, 1000};
    private static final long[] STEPS_64 = {1, 16, 32, 64};
    private static final int[] STEP_WIDTHS = {22, 28, 32, 38};

    // the options stay as the player left them (this session)
    private static boolean lastCraftMissing, lastBestEffort, lastAutoStart;

    private final Inventory playerInventory;
    private final PixelButton[] stepButtons = new PixelButton[8];
    private EditBox field;
    private PixelSwitch craftMissing, bestEffort, autoStart;
    private PixelButton next;

    private @Nullable AEKey shownKey;
    private @Nullable String appliedInitialAmount;
    private String fieldValue = "1";
    private int amountPerUnit = 1;
    private boolean shiftSteps;
    private boolean selectPending = true;     // focus and select the amount once its first value is in

    public OrderScreen(OrderMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.playerInventory = playerInventory;
        menu.hideItemSlot();    // the screen shows the item itself
    }

    @Override
    protected void init() {
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        super.init();
        int x = leftPos, y = topPos;

        PixelButton theory = new PixelButton(x + 136, y + 9, 16, 16, Component.empty(),
                (g, bx, by, w, h, hot) -> PixelIcon.draw(g, PixelIcon.LENS, bx + 4, by + 4, TEXT), () -> {
            var stack = menu.getWhatToCraft();
            TheoryScreen.open(stack == null ? null : stack.what(), () -> new OrderScreen(menu, playerInventory, title));
        });
        theory.setTooltip(Tooltip.create(Component.translatable("gui.twinstar.theory.open")));
        addRenderableWidget(theory);
        PixelButton close = new PixelButton(x + 155, y + 9, 16, 16, Component.empty(),
                (g, bx, by, w, h, hot) -> BackArrow.draw(g, bx + 3, by + 4), AESubScreen::goBack);
        close.setTooltip(Tooltip.create(menu.getHost().getMainMenuIcon().getHoverName()));
        addRenderableWidget(close);

        // amount: +1 +10 +100 +1000 over the field, -1 ... -1000 under it
        for (int row = 0; row < 2; row++) {
            int bx = x + 20;
            for (int i = 0; i < 4; i++) {
                int index = row * 4 + i;
                PixelButton b = new PixelButton(bx, y + (row == 0 ? 93 : 135), STEP_WIDTHS[i], 20, Component.empty(), () -> addSteps(index));
                stepButtons[index] = b;
                addRenderableWidget(b);
                bx += STEP_WIDTHS[i] + 6;
            }
        }
        field = new EditBox(font, x + 24, y + 120, 130, 10, Component.translatable("gui.twinstar.order.amount"));
        field.setBordered(false);
        field.setMaxLength(120);
        field.setTextColor(TEXT);
        field.setValue(fieldValue);
        field.setResponder(text -> {
            fieldValue = text;
            field.setTextColor(isRejected() ? BAD : TEXT);
        });
        addRenderableWidget(field);
        setFocused(field);          // typing goes into it at once (refresh() selects it when the amount is known)
        field.setFocused(true);

        craftMissing = option(x + 10, y + 170, "craftMissing", lastCraftMissing, () -> lastCraftMissing = !lastCraftMissing);
        bestEffort = option(x + 10, y + 184, "bestEffort", lastBestEffort, () -> lastBestEffort = !lastBestEffort);
        autoStart = option(x + 10, y + 198, "autoStart", lastAutoStart, () -> lastAutoStart = !lastAutoStart);

        PixelButton original = new PixelButton(x + 7, y + 214, 70, 20, Component.translatable("gui.twinstar.order.original"), this::useOriginal);
        original.setTooltip(Tooltip.create(Component.translatable("gui.twinstar.order.original.tooltip")));
        addRenderableWidget(original);
        next = new PixelButton(x + 109, y + 214, 62, 20, Component.translatable("gui.twinstar.order.plan"), this::confirm);
        addRenderableWidget(next);
        shiftSteps = !shiftSteps;       // captions are written again
        updateCaptions();
        refresh();
    }

    private PixelSwitch option(int x, int y, String id, boolean on, Runnable onChange) {
        PixelSwitch s = new PixelSwitch(x, y, Component.translatable("gui.twinstar.order." + id), on, onChange);
        s.setTooltip(Tooltip.create(Component.translatable("gui.twinstar.order." + id + ".tooltip")));
        addRenderableWidget(s);
        return s;
    }

    // ── content ──

    /** Follows the menu (item, the starting amount) and shift. */
    private void refresh() {
        GenericStack what = menu.getWhatToCraft();
        if (what != null) {
            AEKey key = what.what();
            if (!key.equals(shownKey)) {
                shownKey = key;
                amountPerUnit = Math.max(1, key.getAmountPerUnit());
            }
            // the item and the starting amount may arrive in either order: follow the amount once it changes
            if (!menu.initialAmount.equals(appliedInitialAmount)) {
                field.setValue(menu.initialAmount);
                appliedInitialAmount = menu.initialAmount;
                selectPending = true;
            }
        }
        boolean shift = Screen.hasShiftDown() || Screen.hasControlDown();
        if (shift != shiftSteps)
            updateCaptions();
        shiftSteps = shift;
        followServer();
        field.setTextColor(isRejected() ? BAD : TEXT);
        next.active = isValid();
        if (selectPending && appliedInitialAmount != null)
            focusAmount();
    }

    private void updateCaptions() {
        boolean shift = Screen.hasShiftDown() || Screen.hasControlDown();
        shiftSteps = shift;
        for (int i = 0; i < 8; i++) {
            long s = step(i);
            stepButtons[i].setMessage(Component.literal((s > 0 ? "+" : "") + s));
        }
    }

    /** The item being ordered, for JEI and EMI (their A key bookmarks it): the mouse on its card (icon, name, amounts). */
    @Override
    public @Nullable KeyHit keyAt(double mx, double my) {
        GenericStack what = menu.getWhatToCraft();
        if (what == null || !UiKit.inside(mx, my, leftPos + 7, topPos + 33, 164, 45))
            return null;
        return new KeyHit(what.what(), leftPos + 7, topPos + 33, 164, 45);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        field.tick();
        refresh();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.blit(UiKit.ORDER_PANEL, x, y, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
        TwinStarBadge.draw(g, x + 3, y + 1);
        g.drawString(font, Component.translatable("gui.twinstar.order.title").withStyle(s -> s.withBold(true)), x + 38, y + 12, UiKit.TITLE, false);

        // the item card
        UiKit.nineSlice(g, UiKit.INSET, x + 7, y + 33, 164, 45, 5);
        UiKit.nineSlice(g, UiKit.INSET_TRACK, x + 10, y + 36, 18, 18, 2);
        GenericStack what = menu.getWhatToCraft();
        if (what != null) {
            AEKey key = what.what();
            AEKeyRendering.drawInGui(minecraft, g, x + 11, y + 37, key);
            int tx = x + 32, room = 134;
            g.drawString(font, font.plainSubstrByWidth(AEKeyRendering.getDisplayName(key).getString(), room), tx, y + 36, TEXT, false);
            Component stock = menu.infinite ? PlanUI.coloured(Component.translatable("gui.twinstar.order.infinite"), GOOD)
                    : Component.translatable("gui.twinstar.order.stock", menu.stockShort);
            g.drawString(font, stock, tx, y + 47, TEXT, false);
        }
        Component routes = menu.routes > 0 ? Component.translatable("gui.twinstar.order.routes", menu.routes)
                : PlanUI.coloured(Component.translatable("gui.twinstar.order.no_routes"), DIM);
        g.drawString(font, routes, x + 32, y + 58, TEXT, false);
        g.drawString(font, isHuge() ? PlanUI.coloured(Component.translatable("gui.twinstar.order.huge"), BUSY)
                : PlanUI.coloured(Component.translatable(menu.upToDate ? "gui.twinstar.order.up_to_date"
                : "gui.twinstar.order.updating"), menu.upToDate ? GOOD : BUSY), x + 32, y + 69, TEXT, false);

        g.drawString(font, Component.translatable("gui.twinstar.order.amount"), x + 7, y + 82, TEXT, false);
        UiKit.box(g, x + 20, y + 116, 138, 16, 0xFF040408, UiKit.EDGE);
        g.drawString(font, Component.translatable("gui.twinstar.order.options"), x + 7, y + 159, TEXT, false);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // drawn in renderBg
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        // tooltips of the card
        GenericStack what = menu.getWhatToCraft();
        if (what != null) {
            AEKey key = what.what();
            if (UiKit.inside(mouseX, mouseY, leftPos + 10, topPos + 36, 18, 18))
                g.renderTooltip(font, AEKeyRendering.getTooltip(key), Optional.empty(), mouseX, mouseY);
            else if (!menu.infinite && UiKit.inside(mouseX, mouseY, leftPos + 32, topPos + 47, 134, 10))
                g.renderTooltip(font, List.of(Component.literal(menu.stockFull)), Optional.empty(), mouseX, mouseY);
        }
        if (UiKit.inside(mouseX, mouseY, leftPos + 32, topPos + 69, 134, 10))
            g.renderTooltip(font, List.of(Component.translatable(menu.upToDate
                    ? "gui.twinstar.order.up_to_date.tooltip" : "gui.twinstar.order.updating.tooltip")), Optional.empty(), mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (field.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirm();
                return true;
            }
            return field.keyPressed(keyCode, scanCode, modifiers) || field.canConsumeInput();    // E must not close it
        }
        if (super.keyPressed(keyCode, scanCode, modifiers))
            return true;
        // Enter anywhere plans, as the button does (nothing while the amount is not a valid one)
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        return false;
    }

    /** The amount field has the keyboard with its text selected: the player can type over it at once. */
    private void focusAmount() {
        setFocused(field);
        field.setFocused(true);
        field.moveCursorToEnd();
        field.setHighlightPos(0);
        selectPending = false;
    }

    // ── amount (the server judges and works out; this only draws what it says) ──

    private String fieldText() {
        return fieldValue;
    }

    /** The server found the text in the field to be an amount to order. */
    private boolean isValid() {
        return menu.verdict > 0 && menu.checked.equals(fieldText());
    }

    /** A number the order screen warns about: planning it may be slow and heavy. */
    private boolean isHuge() {
        return menu.verdict == 2 && menu.checked.equals(fieldText());
    }

    /** The server said the text is no amount (a text it has not judged yet is not red). */
    private boolean isRejected() {
        return menu.verdict == 0 && menu.checked.equals(fieldText());
    }

    /** Asks the server about the field once the player has paused typing, and takes in a +/- result. */
    private void followServer() {
        String text = fieldText();
        if (!text.equals(lastSeen)) {
            lastSeen = text;
            idleTicks = 0;
        } else if (!text.equals(sentText) && ++idleTicks >= CHECK_DELAY_TICKS) {
            sentText = text;
            menu.check(text);
        }
        if (menu.stepSeq != appliedStep) {
            appliedStep = menu.stepSeq;
            field.setValue(menu.stepped);
        }
    }

    private long step(int index) {
        long s = (shiftSteps ? STEPS_64 : STEPS_1000)[index % 4];
        return index < 4 ? s : -s;
    }

    /** A +/- button: the server adds the step to the text and sends the new text back. */
    private void addSteps(int index) {
        menu.step(new OrderMenu.Step(fieldText(), step(index)));
    }

    // ── actions ──

    private void confirm() {
        if (isValid())
            menu.confirm(new OrderMenu.Request(fieldText(), craftMissing.isOn(), bestEffort.isOn(), autoStart.isOn()));
    }

    private void useOriginal() {
        menu.useOriginal(fieldText());
    }
}
