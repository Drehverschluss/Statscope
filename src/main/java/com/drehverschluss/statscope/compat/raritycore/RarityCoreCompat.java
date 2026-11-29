package com.drehverschluss.statscope.compat.raritycore;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.yanbwe.raritycore.api.RarityCoreAPI;
import org.yanbwe.raritycore.util.ComponentBuilder;

/**
 * RarityCore: the tier (text, color, stars) from {@link RarityCoreAPI} as the first part of the type line. RarityCore's
 * own line ({@code rarity.core.<n>}) is dropped ({@code replaced_by: raritycore:rarity}); the tier only shows when
 * RarityCore would have written its line (its own display settings decide).
 */
public final class RarityCoreCompat implements CompatProvider {
    public static final String SOURCE = "raritycore:rarity";
    /** Id of the rule that recognizes RarityCore's own line (rules file). */
    public static final String RULE = "raritycore_tier";

    @Override
    public String id() {
        return "raritycore";
    }

    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        int rarity = RarityCoreAPI.getRarity(stack);
        if (!RarityCoreAPI.isValidRarity(rarity)) return;
        int color = RarityCoreAPI.getRarityColor(rarity);
        out.rarity(new DataOutput.Rarity(Component.translatable("rarity.core." + rarity), color,
            ComponentBuilder.buildRarityComponent(rarity, color), RULE));
        out.activate(SOURCE);
    }
}
