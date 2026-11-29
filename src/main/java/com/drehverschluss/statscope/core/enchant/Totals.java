package com.drehverschluss.statscope.core.enchant;

import java.util.List;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * Totals of attribute lines with enchantment shares (phase 3.5): NeoForge's merging of base attributes plus the damage
 * an enchantment adds per hit, and the folding of an enchantment's percent modifier into the item's own value.
 */
public final class Totals {
    private Totals() {}

    /**
     * Merged base attribute like NeoForge shows it (base modifier + the player's base value, then every child modifier
     * in order), plus damage per hit of enchantments on top (Sharpness: added after all multipliers, Player.attack).
     *
     * @return {total, flat sum} — the flat sum is what "multiplied base" modifiers multiply
     */
    public static double[] merged(double entityBase, double baseAmount, List<AttributeModifier> children, double perHit) {
        double b = baseAmount + entityBase, amt = b;
        for (AttributeModifier m : children) {
            switch (m.operation()) {
                case ADD_VALUE -> b = amt = amt + m.amount();
                case ADD_MULTIPLIED_BASE -> amt += m.amount() * b;
                case ADD_MULTIPLIED_TOTAL -> amt *= 1 + m.amount();
            }
        }
        return new double[] {amt + perHit, b};
    }

    /**
     * Adds an enchantment modifier to an existing total (Power +40% on "8 Ranged Damage" → 11.2).
     *
     * @param addBase flat sum of the existing line (what "multiplied base" multiplies)
     */
    public static double fold(double total, double addBase, AttributeModifier.Operation op, double amount) {
        return switch (op) {
            case ADD_VALUE -> total + amount;
            case ADD_MULTIPLIED_BASE -> total + addBase * amount;
            case ADD_MULTIPLIED_TOTAL -> total * (1 + amount);
        };
    }
}
