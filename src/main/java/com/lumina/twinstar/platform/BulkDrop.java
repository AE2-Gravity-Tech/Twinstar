package com.lumina.twinstar.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Any number of one item lying in the world as few item entities: the stack of each really holds that many, far past the
 * item's stack size, so whatever takes dropped items takes all it can in one go. An entity per 64 made a large push lag:
 * a million items was 15,625 entities. {@code ItemEntityMixin} keeps such a stack through saving.
 */
public final class BulkDrop {
    /** The most one entity holds; far enough from the int limit that a recipe can still multiply it a little. */
    public static final int MOST = 1_000_000_000;

    private BulkDrop() {
    }

    /** Puts {@code amount} of {@code item} into the world, lying there for good. */
    public static void spawn(ServerLevel level, double x, double y, double z, ItemStack item, long amount, double upward) {
        for (long left = item.isEmpty() ? 0 : amount; left > 0; left -= MOST) {
            ItemEntity e = new ItemEntity(level, x, y, z, item.copyWithCount((int) Math.min(MOST, left)), 0, upward, 0);
            e.setUnlimitedLifetime();
            e.setPickUpDelay(40);
            level.addFreshEntity(e);
        }
    }
}
