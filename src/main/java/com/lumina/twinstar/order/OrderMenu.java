package com.lumina.twinstar.order;

import com.lumina.corelib.util.AmountParser;
import com.lumina.corelib.util.BigAmountFormat;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.ISubMenuHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.ISubMenu;
import appeng.menu.MenuOpener;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.locator.MenuHostLocator;
import appeng.menu.me.crafting.CraftAmountMenu;
import appeng.menu.slot.AppEngSlot;
import appeng.menu.slot.InaccessibleSlot;
import appeng.util.inv.AppEngInternalInventory;
import com.lumina.twinstar.api.ITwinStarService;
import com.lumina.twinstar.service.TwinStarService;
import com.lumina.twinstar.storage.TwinstarContent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;

/**
 * The twin-star order menu: replaces AE2's amount screen on grids with a working hub (the amount
 * field there is also extended by other mods, each with its own limits). Shows what the network has
 * of the item; any amount up to the order limit, with the order options as switches; "next" opens
 * the twin-star plan screen. "Use the original screen" sends the player to AE2's amount screen (as
 * other mods extend it) with the same item, where the other planners take over.
 */
public class OrderMenu extends AEBaseMenu implements ISubMenu {
    private static final String CONFIRM = "confirm";
    private static final String ORIGINAL = "original";
    private static final String CHECK = "check";
    private static final String STEP = "step";
    private static final int MAX_TEXT = 200;
    /** item info is refreshed this often (the infinite-source probe asks the storage) */
    private static final int INFO_EVERY_TICKS = 10;

    /**
     * What "next" sends: the amount as the player typed it (a number or an expression, in display units) and the order
     * options. The server works the exact amount out itself: the client only shows numbers, so none has to travel.
     */
    public record Request(String amount, boolean craftMissing, boolean bestEffort, boolean autoStart) {
    }

    /** A +/- button: the field text and the step, in display units. */
    public record Step(String text, long delta) {
    }

    /** The network stock of the item as the screen shows it (short form for the line, full form for the tooltip). */
    @GuiSync(10)
    public String stockShort = "0";
    @GuiSync(22)
    public String stockFull = "0";
    @GuiSync(11)
    public boolean infinite;
    /** Patterns on the network that make the item. */
    @GuiSync(12)
    public int routes;
    /** The engine has every pattern and stock change (plans are current). */
    @GuiSync(13)
    public boolean upToDate = true;
    /** The text the field starts with (any size: back from the plan screen keeps it); the server works it out. */
    @GuiSync(14)
    public String initialAmount = "1";
    /** The field text the server last judged, and what it found: 0 not an amount, 1 fine, 2 fine but huge. */
    @GuiSync(15)
    public String checked = "";
    @GuiSync(16)
    public int verdict;
    /** The field text after a +/- button (the server works the sum out); a new {@code stepSeq} means a new text. */
    @GuiSync(17)
    public String stepped = "";
    @GuiSync(18)
    public int stepSeq;

    private final ISubMenuHost host;
    private final AppEngSlot craftingItem;
    private @Nullable AEKey whatToCraft;
    private int ticks;

    public OrderMenu(int id, Inventory playerInventory, ISubMenuHost host) {
        super(TwinstarContent.ORDER_MENU.get(), id, playerInventory, host);
        this.host = host;
        this.craftingItem = new InaccessibleSlot(new AppEngInternalInventory(1), 0);
        this.craftingItem.setHideAmount(true);
        addSlot(craftingItem, SlotSemantics.MACHINE_OUTPUT);
        registerClientAction(CONFIRM, Request.class, this::confirm);
        registerClientAction(ORIGINAL, String.class, this::useOriginal);
        registerClientAction(CHECK, String.class, this::check);
        registerClientAction(STEP, Step.class, this::step);
    }

    public static void open(ServerPlayer player, MenuHostLocator locator, AEKey whatToCraft, int initialAmount) {
        open(player, locator, whatToCraft, BigInteger.valueOf(Math.max(1, initialAmount)));
    }

    public static void open(ServerPlayer player, MenuHostLocator locator, AEKey whatToCraft, BigInteger initialAmount) {
        MenuOpener.open(TwinstarContent.ORDER_MENU.get(), player, locator);
        if (player.containerMenu instanceof OrderMenu menu) {
            menu.whatToCraft = Objects.requireNonNull(whatToCraft, "whatToCraft");
            menu.craftingItem.set(GenericStack.wrapInItemStack(whatToCraft, 1));
            menu.initialAmount = fieldText(initialAmount, whatToCraft);
            menu.refreshInfo();
            menu.broadcastChanges();
        }
    }

    /** The amount base units of a typed text for the shown item, as a decimal; null if it is no amount. */
    private @Nullable BigDecimal baseOf(String text) {
        if (whatToCraft == null || text == null || text.length() > MAX_TEXT)
            return null;
        BigDecimal v = AmountParser.parse(text);
        if (v == null)
            return null;
        BigDecimal base = v.multiply(BigDecimal.valueOf(Math.max(1, whatToCraft.getAmountPerUnit()))).stripTrailingZeros();
        return base.scale() > 0 ? null : base;
    }

    /** The client asks whether the text in its field is an amount to order: it only draws the answer. */
    public void check(String text) {
        if (!isServerSide()) {
            sendClientAction(CHECK, text);
            return;
        }
        BigDecimal base = baseOf(text);
        checked = text == null ? "" : text;
        verdict = base == null || base.signum() <= 0 || AmountParser.beyondLimit(base) ? 0
                : AmountParser.isHuge(base) ? 2 : 1;
    }

    /**
     * A +/- button, as AE2's amount buttons do: kept between 1 and the largest amount, and from exactly 1 a step larger
     * than 1 replaces it (1, +1000 gives 1000, not 1001).
     */
    public void step(Step request) {
        if (!isServerSide()) {
            sendClientAction(STEP, request);
            return;
        }
        if (request.text() == null || request.text().length() > MAX_TEXT)
            return;
        BigDecimal current = AmountParser.parse(request.text());
        if (current == null)
            current = BigDecimal.ZERO;
        long delta = request.delta();
        BigDecimal next = current.add(BigDecimal.valueOf(delta));
        if (next.compareTo(BigDecimal.ONE) < 0)
            next = BigDecimal.ONE;
        else if (next.compareTo(AmountParser.maxValue()) > 0)
            next = AmountParser.maxValue();
        else if (current.compareTo(BigDecimal.ONE) == 0 && delta > 1)
            next = next.subtract(BigDecimal.ONE);
        stepped = AmountParser.displayText(next);
        stepSeq++;
    }

    /** An amount in base units as the field shows it (display units). */
    private static String fieldText(BigInteger baseUnits, AEKey key) {
        try {
            return AmountParser.displayText(new BigDecimal(baseUnits).divide(BigDecimal.valueOf(Math.max(1, key.getAmountPerUnit()))));
        } catch (ArithmeticException e) {
            return "1";
        }
    }

    @Override
    public ISubMenuHost getHost() {
        return host;
    }

    /** Client: the slot only carries the item to the screen, which draws the item itself. */
    public void hideItemSlot() {
        craftingItem.setActive(false);
    }

    /** The item on the client, from the synced slot. */
    public @Nullable GenericStack getWhatToCraft() {
        return GenericStack.unwrapItemStack(craftingItem.getItem());
    }

    private @Nullable TwinStarService service() {
        IGrid grid = OrderFlow.gridOf(getActionHost());
        if (grid == null)
            return null;
        ITwinStarService s = grid.getService(ITwinStarService.class);
        return s instanceof TwinStarService ts ? ts : null;
    }

    private void refreshInfo() {
        TwinStarService service = service();
        if (service == null || whatToCraft == null)
            return;
        TwinStarService.OrderInfo info = service.orderInfo(whatToCraft);
        int perUnit = whatToCraft.getAmountPerUnit();
        String unit = whatToCraft.getUnitSymbol() != null ? whatToCraft.getUnitSymbol() : "";
        stockShort = BigAmountFormat.shortForm(info.stock(), perUnit, unit);
        stockFull = BigAmountFormat.fullForm(info.stock(), perUnit, unit);
        infinite = info.infinite();
        routes = info.routes();
        upToDate = info.upToDate();
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide() && ++ticks % INFO_EVERY_TICKS == 0)
            refreshInfo();
        super.broadcastChanges();
    }

    public void confirm(Request request) {
        if (!isServerSide()) {
            PlanClock.pressed();
            sendClientAction(CONFIRM, request);
            return;
        }
        if (whatToCraft == null)
            return;
        BigInteger amount = AmountParser.parseBaseUnits(String.valueOf(request.amount()), whatToCraft.getAmountPerUnit(),
                java.math.RoundingMode.UNNECESSARY);
        if (amount == null || amount.signum() <= 0 || !(getPlayer() instanceof ServerPlayer player))
            return;
        OrderFlow.startTwinStar(player, OrderFlow.gridOf(getActionHost()), getLocator(),
                () -> host.returnToMainMenu(player, this), whatToCraft, amount,
                request.craftMissing(), request.bestEffort(), request.autoStart());
    }

    /** To AE2's amount screen (as other mods extend it), keeping the item; {@code amount} is the typed text's value if it fits an int. */
    public void useOriginal(String amount) {
        if (!isServerSide()) {
            sendClientAction(ORIGINAL, amount);
            return;
        }
        MenuHostLocator locator = getLocator();
        if (whatToCraft == null || locator == null || !(getPlayer() instanceof ServerPlayer player))
            return;
        int initial = 1;
        BigInteger v = AmountParser.parseBaseUnits(String.valueOf(amount), whatToCraft.getAmountPerUnit(),
                java.math.RoundingMode.UNNECESSARY);
        if (v != null && v.signum() > 0)
            initial = v.min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue();
        OrderFlow.skipOnce(player);
        CraftAmountMenu.open(player, locator, whatToCraft, initial);
    }
}
