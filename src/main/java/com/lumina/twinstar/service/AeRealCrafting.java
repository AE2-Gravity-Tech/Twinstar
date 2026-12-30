package com.lumina.twinstar.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import com.lumina.twinstar.algorithm.execution.RealCrafting;
import com.lumina.twinstar.algorithm.model.Amount;
import com.lumina.twinstar.algorithm.ae2.ItemIndex;
import com.lumina.twinstar.algorithm.ae2.WorkstationCraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import org.jetbrains.annotations.Nullable;

/**
 * The recipe of an AE2 crafting pattern run for real, as a molecular assembler would: the pattern's slots are filled with the items the
 * hub actually uses, the recipe makes the result and says what it leaves behind. A twin-star pattern that names a crafting table or the
 * like is run by that block's recipe ({@link WorkstationCraft}).
 */
final class AeRealCrafting implements RealCrafting {
    private final ItemIndex index;
    private final ServerLevel level;
    /** the recipe of a pattern that names a crafting table or the like */
    private final Function<IPatternDetails, @Nullable WorkstationCraft> workstations;

    AeRealCrafting(ItemIndex index, ServerLevel level, Function<IPatternDetails, @Nullable WorkstationCraft> workstations) {
        this.index = index;
        this.level = level;
        this.workstations = workstations;
    }

    @Override
    public boolean handles(Object pattern) {
        return pattern instanceof IMolecularAssemblerSupportedPattern
                || pattern instanceof IPatternDetails details && workstations.apply(details) != null;
    }

    @Override
    public int worn(int before, Outcome after) {
        AEKey was = index.keyOf(before);
        if (!(was instanceof AEItemKey tool))
            return -1;
        for (int i = 0; i < after.items().length; i++)
            if (index.keyOf(after.items()[i]) instanceof AEItemKey now && now.getItem() == tool.getItem() && !now.equals(tool))
                return i;
        return -1;
    }

    private @Nullable Outcome craftWorkstation(IPatternDetails pattern, int[] slotItems) {
        WorkstationCraft craft = workstations.apply(pattern);
        if (craft == null || pattern.getInputs().length != slotItems.length)
            return null;
        List<AEKey> materials = new ArrayList<>();
        for (int item : slotItems)
            materials.add(index.keyOf(item));
        Map<AEKey, Long> left = craft.leftovers(materials, level);
        if (left == null)
            return null;
        int[] items = new int[1 + left.size()];
        Amount[] amounts = new Amount[items.length];
        items[0] = index.idOf(craft.product());
        amounts[0] = Amount.of(craft.amount());
        int i = 1;
        for (Map.Entry<AEKey, Long> rest : left.entrySet()) {
            items[i] = index.idOf(rest.getKey());
            amounts[i++] = Amount.of(rest.getValue());
        }
        return new Outcome(items, amounts);
    }

    @Override
    public @Nullable Outcome craft(Object pattern, int[] slotItems) {
        if (!(pattern instanceof IMolecularAssemblerSupportedPattern crafting))
            return craftWorkstation((IPatternDetails) pattern, slotItems);
        var inputs = crafting.getInputs();
        if (inputs.length != slotItems.length)
            return null;
        KeyCounter[] table = new KeyCounter[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            AEKey key = index.keyOf(slotItems[i]);
            if (key == null)
                return null;
            if (!inputs[i].isValid(key, level))
                return null;     // not an item this slot takes
            table[i] = new KeyCounter();
            table[i].add(key, Math.max(1, inputs[i].getMultiplier()));
        }
        ItemStack[] cells = new ItemStack[9];
        Arrays.fill(cells, ItemStack.EMPTY);
        try {
            crafting.fillCraftingGrid(table, (slot, stack) -> cells[slot] = stack);
            CraftingInput input = CraftingInput.of(3, 3, Arrays.asList(cells));
            // the pattern's own recipe, as a molecular assembler runs it (the items must be ones its slots take)
            ItemStack result = crafting.assemble(input, level);
            if (result.isEmpty())
                return null;
            List<ItemStack> made = new ArrayList<>();
            made.add(result);
            for (ItemStack left : crafting.getRemainingItems(input))
                if (!left.isEmpty())
                    made.add(left);
            int[] items = new int[made.size()];
            Amount[] amounts = new Amount[made.size()];
            for (int i = 0; i < items.length; i++) {
                items[i] = index.idOf(AEItemKey.of(made.get(i)));
                amounts[i] = Amount.of(made.get(i).getCount());
            }
            return new Outcome(items, amounts);
        } catch (RuntimeException e) {
            return null;     // the recipe did not take them: the caller uses the pattern's own lists
        }
    }
}
