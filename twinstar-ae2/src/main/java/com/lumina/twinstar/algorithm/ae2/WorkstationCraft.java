package com.lumina.twinstar.algorithm.ae2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * The real recipe behind a pattern that names a crafting table, stonecutter or smithing table ({@link WorkstationRecipes}), run as the
 * block would: with the items really used, giving what the recipe gives and leaving what it leaves (a bucket, a worn tool).
 */
public final class WorkstationCraft {
    private final Recipe<?> recipe;
    /** what the pattern makes with it, all its runs together */
    private final AEItemKey product;
    private final long amount;
    /** per ingredient the cell it lies in; null when the recipe cannot be laid out (larger than 3x3) */
    private final int @Nullable [] cells;
    /** [ingredient][material of the pattern]: in how many runs the material is that ingredient */
    private final long[][] share;

    WorkstationCraft(Recipe<?> recipe, AEItemKey product, long amount, int @Nullable [] cells, long[][] share) {
        this.recipe = recipe;
        this.product = product;
        this.amount = amount;
        this.cells = cells;
        this.share = share;
    }

    public AEItemKey product() {
        return product;
    }

    public long amount() {
        return amount;
    }

    /** Where the ingredients lie, by their place in the recipe's list; null when there is no room for them. */
    static int @Nullable [] cells(Recipe<?> recipe, List<Integer> places) {
        int[] cells = new int[places.size()];
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 0;
        if (width > 3)
            return null;
        for (int i = 0; i < cells.length; i++) {
            int at = places.get(i);
            cells[i] = width > 0 ? at / width * 3 + at % width : i;
            if (cells[i] >= 9)
                return null;
        }
        return cells;
    }

    /**
     * The pattern made once from {@code materials} (one per material of the pattern, in its order): what is left behind, or null when
     * the recipe does not make the pattern's product of them.
     */
    public @Nullable Map<AEKey, Long> leftovers(List<? extends AEKey> materials, Level level) {
        if (cells == null)
            return null;
        long[][] left = new long[share.length][];
        for (int i = 0; i < left.length; i++)
            left[i] = share[i].clone();
        int[] at = new int[left.length];
        Map<AEKey, Long> out = new LinkedHashMap<>();
        long made = 0;
        try {
            while (made < amount) {
                // as many runs as go with the same items in every cell
                long runs = Long.MAX_VALUE;
                ItemStack[] table = new ItemStack[9];
                Arrays.fill(table, ItemStack.EMPTY);
                for (int i = 0; i < left.length; i++) {
                    while (at[i] < left[i].length && left[i][at[i]] == 0)
                        at[i]++;
                    if (at[i] == left[i].length || !(materials.get(at[i]) instanceof AEItemKey item))
                        return null;
                    runs = Math.min(runs, left[i][at[i]]);
                    table[cells[i]] = item.toStack();
                }
                for (int i = 0; i < left.length; i++)
                    left[i][at[i]] -= runs;
                long one = run(table(table), level, runs, out);
                if (one <= 0)
                    return null;
                made += one * runs;
            }
        } catch (RuntimeException e) {
            return null;     // a mod's recipe that cannot be run outside its block
        }
        return made == amount ? out : null;
    }

    /** One run: how many of the product; 0 when the recipe does not take the items or makes something else of them. */
    @SuppressWarnings("unchecked")
    private long run(RecipeInput table, Level level, long runs, Map<AEKey, Long> out) {
        var real = (Recipe<RecipeInput>) recipe;
        if (!real.matches(table, level))
            return 0;
        ItemStack result = real.assemble(table, level.registryAccess());
        if (result.isEmpty() || !product.matches(result))
            return 0;
        for (ItemStack rest : real.getRemainingItems(table))
            if (!rest.isEmpty())
                out.merge(AEItemKey.of(rest), rest.getCount() * runs, Long::sum);
        return result.getCount();
    }

    private RecipeInput table(ItemStack[] cells) {
        if (recipe instanceof CraftingRecipe)
            return CraftingInput.of(3, 3, Arrays.asList(cells));
        if (recipe instanceof SmithingRecipe)
            return new SmithingRecipeInput(cells[0], cells[1], cells[2]);
        return new SingleRecipeInput(cells[0]);
    }

    /** What the pattern leaves behind when made as it is written: by the recipe, or by what each material leaves if it cannot be run. */
    public Map<AEKey, Long> leftoversAsWritten(List<GenericStack> materials, Level level) {
        Map<AEKey, Long> real = leftovers(materials.stream().map(GenericStack::what).toList(), level);
        return real != null ? real : ofItems(materials);
    }

    /** What crafting leaves of the materials by themselves: the bucket of a water bucket. */
    static Map<AEKey, Long> ofItems(List<GenericStack> materials) {
        Map<AEKey, Long> out = new LinkedHashMap<>();
        for (GenericStack in : materials)
            if (in.what() instanceof AEItemKey item) {
                ItemStack rest = item.toStack().getCraftingRemainingItem();
                if (!rest.isEmpty())
                    out.merge(AEItemKey.of(rest), in.amount() * rest.getCount(), Long::sum);
            }
        return out;
    }
}
