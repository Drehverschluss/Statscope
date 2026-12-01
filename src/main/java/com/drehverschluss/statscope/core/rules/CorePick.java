package com.drehverschluss.statscope.core.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Choice of the core stats of a template (concept 3.1, 0.1.1) on plain data, so it can be tested without a game.
 * Candidates are the item's base lines (attributes from the item definition and the power level); attributes that only
 * affixes or gems give never take part (concept 15.1).
 */
public final class CorePick {
    private CorePick() {}

    /**
     * A base line of the item.
     *
     * @param foldable the attribute is a spell school whose name ends with the name the schools share ("Fire Spell Power")
     * @param index    position in the item's lines (keeps two lines of the same attribute and total apart)
     */
    public record Candidate(ResourceLocation attribute, double total, boolean foldable, int index) {}

    /**
     * The candidate for one core stat slot, or null. FIRST: the first candidate attribute the item has. MAX: the largest
     * total, compared only among attributes of the same kind as the first one the item has (spell schools with spell
     * schools, other attributes with other attributes; 0.1.1, concept 15.6).
     */
    @Nullable
    public static Candidate pick(CoreStatSpec spec, List<Candidate> candidates, Set<Candidate> taken, Set<ResourceLocation> schools) {
        Candidate best = null;
        Boolean kind = null;
        for (ResourceLocation id : spec.attributes()) {
            for (Candidate c : candidates) {
                if (taken.contains(c) || !c.attribute().equals(id)) continue;
                if (spec.pick() == CoreStatSpec.Pick.FIRST) return c;
                boolean school = schools.contains(id);
                if (kind == null) kind = school;
                else if (kind != school) continue;
                if (best == null || c.total() > best.total()) best = c;
            }
        }
        return best;
    }

    /**
     * Every spell school the item has, highest total first (0.1.1, concept 15.10); equal totals keep the order of the
     * schools (Spell Power's registry, then the rule files; HALT 1: also for Healing Power).
     */
    public static List<Candidate> schools(List<Candidate> candidates, Set<Candidate> taken, Set<ResourceLocation> schools) {
        List<Candidate> found = new ArrayList<>();
        for (ResourceLocation id : schools) {
            for (Candidate c : candidates) if (!taken.contains(c) && !found.contains(c) && c.attribute().equals(id)) found.add(c);
        }
        found.sort(Comparator.comparingDouble(c -> -c.total())); // stable: equal totals keep the school order
        return found;
    }

    /**
     * A school of Spell Power's registry counts as a spell school (0.1.1, concept 15.9): only the magic archetype (More RPG
     * Library adds archery and melee schools that use ranged or attack damage) and not the generic school.
     */
    public static boolean countsAsSchool(String archetype, ResourceLocation id) {
        return "MAGIC".equals(archetype) && !id.equals(ResourceLocation.fromNamespaceAndPath("spell_power", "generic"));
    }

    /**
     * The school's own part of its name: "Fire" from "Fire Spell Power" (shared name "Spell Power"), "Arkane" from "Arkane
     * Zauberkraft", "Feuer" from "Feuer-Zauberkraft"; null if the name does not end with the shared name ("Healing Power").
     */
    @Nullable
    public static String shortName(String name, @Nullable String generic) {
        if (generic == null || generic.isBlank()) return null;
        String n = name.strip(), g = generic.strip();
        if (!n.endsWith(g) || n.length() == g.length()) return null;
        String rest = n.substring(0, n.length() - g.length()).replaceAll("[\\s\\-–]+$", "").strip();
        return rest.isEmpty() ? null : rest;
    }
}
