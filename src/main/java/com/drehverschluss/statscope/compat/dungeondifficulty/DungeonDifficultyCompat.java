package com.drehverschluss.statscope.compat.dungeondifficulty;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.AttributePart;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Dungeon Difficulty, data only (no compile dependency): the power level from {@code custom_data} "dd.rsf" for the
 * factor shown with the info key, and its per-slot health bonus ({@code dungeon_difficulty:power_boost_<slot>}), which
 * counts to the base value. The "Power Level" line itself is moved by a key rule.
 */
public final class DungeonDifficultyCompat implements CompatProvider {
    private static final String LEVEL_KEY = "dd.rsf";

    @Override
    public String id() {
        return "dungeon_difficulty";
    }

    @Override
    public void describeModifiers(ItemStack stack, com.drehverschluss.statscope.core.style.StyleDef style, ModifierSink sink) {
        sink.part(AttributePart.Kind.POWER, "dungeon_difficulty:power_boost_", null, false, null);
    }

    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        if (!data.contains(LEVEL_KEY)) return;
        CompoundTag tag = data.copyTag();
        if (tag.contains(LEVEL_KEY, net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) out.powerLevel(tag.getInt(LEVEL_KEY));
    }
}
