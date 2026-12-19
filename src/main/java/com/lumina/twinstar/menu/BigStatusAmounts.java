package com.lumina.twinstar.menu;

import appeng.api.stacks.AEKey;
import com.lumina.corelib.util.BigAmountFormat;
import net.minecraft.network.FriendlyByteBuf;

import java.math.BigInteger;

/**
 * Amounts of one CPU-status entry beyond AE2's longs, as the screen shows them: the server works the text out and the
 * client only draws it, so a huge number costs a few bytes on the wire whatever its size. In the job's inventory, sent
 * to machines and not back yet, still to be made; whether more of it comes from an infinite source; the runs making it
 * whose materials stayed in a machine that was taken away; whether a pattern making it waits for someone to offer it
 * again (等樣板); whether what it waits for may have gone into network storage while the hub was down; and how much of
 * it a forced order still lacks from the network (缺少的材料).
 */
public record BigStatusAmounts(Shown stored, Shown active, Shown pending, boolean infinite,
                               String machineLost, boolean waitingPattern,
                               boolean mayBeInNetwork, Shown shortage) {
    /** An amount in its slot form and its tooltip form; empty texts for zero. */
    public record Shown(String slot, String full) {
        public static final Shown NONE = new Shown("", "");

        public static Shown of(AEKey what, BigInteger v) {
            return v.signum() <= 0 ? NONE : new Shown(AmountText.format(what, v, false), AmountText.format(what, v, true));
        }

        public boolean present() {
            return !slot.isEmpty();
        }

        public String text(boolean full) {
            return full ? this.full : slot;
        }

        void write(FriendlyByteBuf buf) {
            buf.writeUtf(slot);
            buf.writeUtf(full);
        }

        static Shown read(FriendlyByteBuf buf) {
            return new Shown(buf.readUtf(), buf.readUtf());
        }
    }

    public static BigStatusAmounts of(AEKey what, BigInteger stored, BigInteger active, BigInteger pending,
                                      boolean infinite, BigInteger machineLost, boolean waitingPattern,
                                      boolean mayBeInNetwork, BigInteger shortage) {
        return new BigStatusAmounts(Shown.of(what, stored), Shown.of(what, active), Shown.of(what, pending), infinite,
                machineLost.signum() <= 0 ? ""
                        : BigAmountFormat.fitsLong(machineLost) ? machineLost.toString() : BigAmountFormat.unitForm(machineLost),
                waitingPattern, mayBeInNetwork, Shown.of(what, shortage));
    }

    public void write(FriendlyByteBuf buf) {
        stored.write(buf);
        active.write(buf);
        pending.write(buf);
        buf.writeBoolean(infinite);
        buf.writeUtf(machineLost);
        buf.writeBoolean(waitingPattern);
        buf.writeBoolean(mayBeInNetwork);
        shortage.write(buf);
    }

    public static BigStatusAmounts read(FriendlyByteBuf buf) {
        // the arguments are read left to right, in the order they were written
        return new BigStatusAmounts(Shown.read(buf), Shown.read(buf), Shown.read(buf), buf.readBoolean(),
                buf.readUtf(), buf.readBoolean(), buf.readBoolean(), Shown.read(buf));
    }
}
