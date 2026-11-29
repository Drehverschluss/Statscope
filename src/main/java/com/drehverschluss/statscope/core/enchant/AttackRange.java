package com.drehverschluss.statscope.core.enchant;

import java.util.List;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * Attack range of a weapon by Better Combat's rule (concept 14.3, {@code PlayerAttackHelper.getRangeWithItem}):
 * <ol>
 *   <li>the item's {@code minecraft:attribute_modifiers} component has an entity interaction range modifier: the player's
 *       range (base value + the item's range modifiers), the weapon's range bonus does not count;</li>
 *   <li>otherwise a fixed {@code attack_range} ≠ 0: exactly that value, range modifiers have no effect;</li>
 *   <li>otherwise the player's range + {@code range_bonus}.</li>
 * </ol>
 * Statscope uses the player's base value instead of the current value (a value of the item, independent of game mode
 * and other equipment) plus the item's own range modifiers (also affixes and gems).
 */
public final class AttackRange {
    private AttackRange() {}

    /**
     * @param caseNo        1, 2 or 3 as above
     * @param modifiersWork the item's range modifiers count (not in case 2)
     */
    public record Result(double value, int caseNo, double base, double bonus, boolean modifiersWork) {}

    /**
     * @param playerBase  base value of the player's entity interaction range (3.0)
     * @param modifiers   the item's entity interaction range modifiers in the main hand
     * @param inComponent one of them is in the item's attribute_modifiers component
     * @param fixedRange  Better Combat's attack_range (0 = none)
     * @param rangeBonus  Better Combat's range_bonus
     */
    public static Result compute(double playerBase, List<AttributeModifier> modifiers, boolean inComponent, double fixedRange, double rangeBonus) {
        if (inComponent) return new Result(apply(playerBase, modifiers), 1, playerBase, 0, true);
        if (fixedRange != 0) return new Result(fixedRange, 2, playerBase, 0, false);
        return new Result(apply(playerBase, modifiers) + rangeBonus, 3, playerBase, rangeBonus, true);
    }

    /** Value of an attribute with these modifiers on top of a base value (vanilla order of operations). */
    public static double apply(double base, List<AttributeModifier> mods) {
        double v = base;
        for (AttributeModifier m : mods) if (m.operation() == AttributeModifier.Operation.ADD_VALUE) v += m.amount();
        double t = v;
        for (AttributeModifier m : mods) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) t += v * m.amount();
        for (AttributeModifier m : mods) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) t *= 1 + m.amount();
        return t;
    }
}
