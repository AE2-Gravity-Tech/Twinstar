package com.lumina.twinstar.algorithm.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import com.lumina.twinstar.algorithm.ae2.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Whether a hub pattern whose "machine" is a crafting table, stonecutter or smithing table (no machine:
 * the black hole finishes it) is a real recipe of that block. A processing pattern holds whatever the
 * player typed into it, so without this one saying "1 dirt → 1000 diamonds" would make diamonds.
 * <p>
 * It is one when some recipe of the block's type has: the pattern's main product as its result, exactly
 * the result's amount per run (k runs: k times as much; less written would lose the rest); the pattern's materials being exactly the
 * recipe's ingredients k times over (a run uses up all of them, so more would be lost); any other product only what the recipe
 * leaves behind (an empty bucket), at most as many. Special recipes (dyed armour, fireworks)
 * and smithing trims say nothing checkable: never.
 */
public final class WorkstationRecipes {
    /** Named as a pattern's machine, these need none (the black hole does it). */
    public static final TagKey<Item> NO_MACHINE =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("twinstar", "no_machine"));
    private static final TagKey<Item> CRAFTING_TABLES =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "player_workstations/crafting_tables"));

    /** A pattern's material: what it may be, and how many. */
    public record In(List<AEKey> options, long amount) {
    }

    private WorkstationRecipes() {
    }

    public static boolean isWorkstation(Item item) {
        return item.builtInRegistryHolder().is(NO_MACHINE);
    }

    /** {@link #find(Item, List, List, Level)} for a pattern as AE2 decoded it. */
    public static @Nullable WorkstationCraft find(Item machine, IPatternDetails details, Level level) {
        List<In> ins = new ArrayList<>();
        for (IPatternDetails.IInput in : details.getInputs()) {
            GenericStack[] possible = in.getPossibleInputs();
            if (possible.length == 0)
                return null;
            List<AEKey> options = new ArrayList<>();
            for (GenericStack g : possible)
                options.add(g.what());
            ins.add(new In(options, Math.multiplyExact(possible[0].amount(), in.getMultiplier())));
        }
        return find(machine, ins, java.util.Arrays.asList(details.getOutputs()), level);
    }

    /** The recipe of the block that the pattern is; null when it is none. */
    public static @Nullable WorkstationCraft find(Item machine, List<In> inputs, List<GenericStack> outputs, Level level) {
        if (outputs.isEmpty() || inputs.isEmpty())
            return null;
        RecipeManager recipes = level.getRecipeManager();
        List<? extends RecipeHolder<?>> candidates;
        if (machine == Items.STONECUTTER)
            candidates = RecipeHolder.all(recipes.getAllRecipesFor(RecipeType.STONECUTTING));
        else if (machine == Items.SMITHING_TABLE)
            candidates = RecipeHolder.all(recipes.getAllRecipesFor(RecipeType.SMITHING));
        else if (machine == Items.CRAFTING_TABLE || machine.builtInRegistryHolder().is(CRAFTING_TABLES))
            candidates = RecipeHolder.all(recipes.getAllRecipesFor(RecipeType.CRAFTING));
        else
            return null;    // a loom, a cartography table
        for (RecipeHolder<?> h : candidates) {
            try {
                WorkstationCraft craft = check(h.value(), inputs, outputs, level);
                if (craft != null)
                    return craft;
            } catch (RuntimeException e) {
                // a mod's recipe that cannot answer outside its machine: not one we can vouch for
            }
        }
        return null;
    }

    private static @Nullable WorkstationCraft check(Recipe<?> recipe, List<In> inputs, List<GenericStack> outputs, Level level) {
        if (recipe.isSpecial() || recipe instanceof SmithingTrimRecipe)
            return null;
        ItemStack result = recipe.getResultItem(level.registryAccess());
        if (result.isEmpty())
            return null;
        Map<AEKey, Long> extras = new LinkedHashMap<>();
        for (GenericStack out : outputs)
            extras.merge(out.what(), out.amount(), Math::addExact);
        // the main product: the recipe's result, so many runs of it
        AEItemKey product = AEItemKey.of(result);
        Long written = extras.remove(product);
        long runs = written == null ? 0 : MaterialMatch.runs(written, result.getCount());
        if (runs == 0)
            return null;
        List<Predicate<ItemStack>> needs = new ArrayList<>();
        List<Integer> places = new ArrayList<>();
        if (recipe instanceof SmithingRecipe smithing) {
            needs.add(smithing::isTemplateIngredient);
            needs.add(smithing::isBaseIngredient);
            needs.add(smithing::isAdditionIngredient);
            places.addAll(List.of(0, 1, 2));
        } else {
            List<Ingredient> list = recipe.getIngredients();
            for (int i = 0; i < list.size(); i++)
                if (!list.get(i).isEmpty()) {
                    needs.add(list.get(i));
                    places.add(i);
                }
        }
        long[][] share = needs.isEmpty() ? null : share(needs, runs, inputs);
        if (share == null)
            return null;
        WorkstationCraft craft = new WorkstationCraft(recipe, product, written, WorkstationCraft.cells(recipe, places), share);
        // anything else that comes out: only what the recipe leaves behind
        if (!extras.isEmpty()) {
            Map<AEKey, Long> left = craft.leftoversAsWritten(inputs.stream().map(in -> new GenericStack(in.options().get(0), in.amount())).toList(), level);
            for (Map.Entry<AEKey, Long> extra : extras.entrySet())
                if (extra.getValue() > left.getOrDefault(extra.getKey(), 0L))
                    return null;
        }
        return craft;
    }

    /**
     * Each need {@code runs} times, each from a material that is right for it whatever option of it
     * comes ({@link MaterialMatch}).
     */
    private static long @Nullable [][] share(List<Predicate<ItemStack>> needs, long runs, List<In> inputs) {
        int n = needs.size(), m = inputs.size();
        boolean[][] fits = new boolean[n][m];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < m; j++) {
                boolean all = true;
                for (AEKey opt : inputs.get(j).options())
                    if (!(opt instanceof AEItemKey item) || !needs.get(i).test(item.toStack())) {
                        all = false;
                        break;
                    }
                fits[i][j] = all;
            }
        long[] amounts = new long[m];
        for (int j = 0; j < m; j++)
            amounts[j] = inputs.get(j).amount();
        return MaterialMatch.share(fits, runs, amounts);
    }
}
