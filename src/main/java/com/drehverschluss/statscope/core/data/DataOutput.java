package com.drehverschluss.statscope.core.data;

import com.drehverschluss.statscope.core.model.TooltipLine;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Collects the data lines of all integrations for one tooltip. */
public final class DataOutput {
    private final List<TooltipLine> lines = new ArrayList<>();
    private final Set<String> activeSources = new HashSet<>();
    private final List<TypePart> typeParts = new ArrayList<>();
    @Nullable
    private Rarity rarity;
    private boolean playerDependent;
    private int powerLevel = -1;

    public void add(TooltipLine line) {
        lines.add(line);
    }

    /**
     * Marks a data source as built for this item: text lines whose rule says {@code "replaced_by": id} are dropped.
     */
    public void activate(String sourceId) {
        activeSources.add(sourceId);
    }

    /**
     * Adds a part to the type line (e.g. the rarity tier), in call order.
     *
     * @param requiresRule the part is only shown if an original line matched this rule id (the mod would have shown
     *                     its own line), or null
     */
    public void typePart(Component part, @Nullable String requiresRule) {
        typeParts.add(new TypePart(part, requiresRule));
    }

    /** A part of the type line. */
    public record TypePart(Component part, @Nullable String requiresRule) {}

    /**
     * Rarity tier of the item (RarityCore) for the head of the type line.
     *
     * @param name         tier name as the mod writes it ("[Legendary]")
     * @param color        tier color (RGB)
     * @param stars        star component, or null
     * @param requiresRule only shown if an original line matched this rule id, or null
     */
    public record Rarity(Component name, int color, @Nullable Component stars, @Nullable String requiresRule) {}

    public void rarity(Rarity r) {
        rarity = r;
    }

    @Nullable
    public Rarity rarity() {
        return rarity;
    }

    /** The tooltip contains parts that depend on the player (short cache lifetime). */
    public void playerDependent() {
        playerDependent = true;
    }

    public void powerLevel(int level) {
        powerLevel = level;
    }

    public List<TooltipLine> lines() {
        return lines;
    }

    public Set<String> activeSources() {
        return activeSources;
    }

    public List<TypePart> typeParts() {
        return typeParts;
    }

    public boolean isPlayerDependent() {
        return playerDependent;
    }

    /** Power level from Dungeon Difficulty, or -1. */
    public int powerLevel() {
        return powerLevel;
    }

    @Nullable
    public TooltipLine first() {
        return lines.isEmpty() ? null : lines.get(0);
    }
}
