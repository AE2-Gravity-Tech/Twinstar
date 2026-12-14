package com.lumina.twinstar.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.stacks.AEKey;
import appeng.core.sync.packets.CraftingStatusPacket;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.crafting.CraftingCPUMenu;
import com.lumina.twinstar.cpu.CpuReportPacket;
import com.lumina.twinstar.cpu.TwinStarCpu;
import appeng.menu.guisync.GuiSync;
import com.lumina.twinstar.menu.PullFromNetworkMenu;
import com.lumina.twinstar.menu.SuspendMenu;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

@Mixin(value = CraftingCPUMenu.class, remap = false)
public abstract class CraftingCPUMenuMixin extends AEBaseMenu implements PullFromNetworkMenu, SuspendMenu {
    @Unique
    private final Map<AEKey, Long> twinstar$serials = new HashMap<>();
    @Unique
    private long twinstar$nextSerial;

    @Unique
    private TwinStarCpu twinstar$cpu;

    /** Synced like AE2's own menu fields (ids 0 and 1 are taken): 0 no hub job, 1 running, 2 paused. */
    @GuiSync(2)
    @Unique
    public int twinstar$pauseState;

    public CraftingCPUMenuMixin(MenuType<?> menuType, int id, Inventory playerInventory, Object host) {
        super(menuType, id, playerInventory, host);
    }

    @Unique
    private static final String twinstar$PULL = "twinstarPullFromNetwork";
    @Unique
    private static final String twinstar$PAUSE = "twinstarToggleSuspended";

    @Inject(method = "<init>", at = @At("TAIL"))
    private void twinstar$init(CallbackInfo ci) {
        registerClientAction(twinstar$PULL, () -> {
            if (twinstar$cpu != null)
                twinstar$cpu.pullFromNetwork();
        });
        registerClientAction(twinstar$PAUSE, () -> {
            if (twinstar$cpu != null)
                twinstar$cpu.toggleSuspended();
        });
    }

    @Override
    public void twinstar$toggleSuspended() {
        sendClientAction(twinstar$PAUSE);
    }

    @Override
    public int twinstar$pauseState() {
        return twinstar$pauseState;
    }

    @Override
    public void twinstar$pullFromNetwork() {
        sendClientAction(twinstar$PULL);
    }

    // wraps the method: another mod may end it from its own HEAD handler (GTLCore does for its CPUs), and the
    // hub's CPU would then stay selected here and go on sending its status over theirs
    @WrapMethod(method = "setCPU")
    private void twinstar$setCPU(ICraftingCPU cpu, Operation<Void> original) {
        twinstar$serials.clear();
        twinstar$cpu = cpu instanceof TwinStarCpu c ? c : null;
        original.call(cpu);
    }

    @Inject(method = "cancelCrafting", at = @At("HEAD"), cancellable = true)
    private void twinstar$cancelCrafting(CallbackInfo ci) {
        if (isServerSide() && twinstar$cpu != null) {
            twinstar$cpu.cancelJob();
            ci.cancel();
        }
    }

    // vanilla's method: named here, SRG in a production AE2 (this mixin does not remap AE2's class)
    @Unique
    private int twinstar$reportTicks;

    @Inject(method = {"broadcastChanges", "m_38946_"}, at = @At("HEAD"))
    private void twinstar$broadcastChanges(CallbackInfo ci) {
        if (isServerSide())
            twinstar$pauseState = twinstar$cpu == null ? 0 : twinstar$cpu.isSuspended() ? 2 : 1;
        if (isServerSide() && twinstar$cpu != null) {
            if (com.lumina.twinstar.algorithm.execution.ExecutionSettings.cpuReport() && twinstar$reportTicks++ % 20 == 0 && getPlayer() instanceof net.minecraft.server.level.ServerPlayer player)
                // memory and speed of the hub's data: once a second is plenty
                com.lumina.twinstar.TwinNet.toPlayer(player, new CpuReportPacket(containerId, twinstar$cpu.report()));
            var status = twinstar$cpu.createStatus(key -> twinstar$serials.computeIfAbsent(key, k -> twinstar$nextSerial++));
            sendPacketToClient(new CraftingStatusPacket(containerId, status));
        }
    }
}
