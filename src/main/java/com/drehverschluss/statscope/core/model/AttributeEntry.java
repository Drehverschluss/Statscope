package com.drehverschluss.statscope.core.model;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.jetbrains.annotations.Nullable;

/**
 * Structured attribute line: total of all modifiers of one attribute in one slot group (base attributes like attack
 * damage merge all operations, others are split by operation, like NeoForge does).
 *
 * @param operation null for merged base attributes
 * @param total     shown value (for base attributes including the player's base value)
 * @param improved  affixes or gems contribute
 * @param star      a contributing affix rolled above its maximum (level above 1)
 */
public record AttributeEntry(ResourceLocation attribute, String slotGroup, @Nullable AttributeModifier.Operation operation,
                             double total, List<AttributePart> parts, boolean improved, boolean star) {
    public boolean hasBase() {
        return parts.stream().anyMatch(AttributePart::isBaseLike);
    }

    public boolean hasGem() {
        return parts.stream().anyMatch(p -> p.kind() == AttributePart.Kind.GEM);
    }

    public boolean enchantOnly() {
        return !parts.isEmpty() && parts.stream().allMatch(p -> p.kind() == AttributePart.Kind.ENCHANT);
    }

    public boolean affixOnly() {
        return !parts.isEmpty() && parts.stream().allMatch(p -> p.kind() == AttributePart.Kind.AFFIX);
    }
}
