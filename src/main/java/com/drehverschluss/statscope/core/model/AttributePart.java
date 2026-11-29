package com.drehverschluss.statscope.core.model;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.jetbrains.annotations.Nullable;

/** One modifier that contributes to an attribute line, split by its origin (concept 3.3). */
public record AttributePart(Kind kind, ResourceLocation modifierId, AttributeModifier.Operation operation, double amount,
                            @Nullable Component label, boolean star) {
    public enum Kind {
        /** Modifier of the item itself (unknown IDs count as base). */
        BASE,
        /** Power level bonus of Dungeon Difficulty, counts as base. */
        POWER,
        /** Modifier of an Apotheosis affix. */
        AFFIX,
        /** Modifier of a socketed gem. */
        GEM,
        /** Effect of an enchantment: its attribute modifier, or damage it adds per hit (Sharpness). */
        ENCHANT
    }

    public boolean isBaseLike() {
        return kind == Kind.BASE || kind == Kind.POWER;
    }
}
