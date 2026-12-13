package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.text.Texts;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * The spell schools Statscope counts (0.1.1, concept 15.9): the schools the integrations report (Spell Power's registry,
 * magic schools only), then the schools of the rule files ({@code categories.caster.school_attributes}, for schools
 * without Spell Power), without those in {@code exclude_school_attributes}. Worked out once per rule set.
 */
public final class Schools {
    private static RuleSet cachedFor;
    private static Set<ResourceLocation> cached = Set.of();
    private static String genericKey;

    private Schools() {}

    public static synchronized Set<ResourceLocation> of(RuleSet rules) {
        if (cachedFor == rules) return cached;
        Set<ResourceLocation> out = new LinkedHashSet<>();
        String[] key = {null};
        for (CompatProvider p : CompatManager.active()) {
            p.spellSchools((attr, generic) -> {
                out.add(attr);
                if (key[0] == null) key[0] = generic;
            });
        }
        out.addAll(rules.schoolAttributes());
        out.removeAll(rules.schoolExclude());
        cached = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(out));
        genericKey = key[0];
        cachedFor = rules;
        return cached;
    }

    /** Spell Power's shared name of the schools ("Spell Power", "Zauberkraft") without an icon, or null. */
    @Nullable
    public static synchronized String genericName() {
        if (genericKey == null) return null;
        String s = Texts.stripIcon(Component.translatable(genericKey).getString()).strip();
        return s.isEmpty() ? null : s;
    }

    /** Icon glyph of the shared name ("Spell Power" of an icon pack), or -1 (0.1.3). */
    public static synchronized int genericIcon() {
        if (genericKey == null) return -1;
        return com.drehverschluss.statscope.core.text.Glyphs.firstIcon(Component.translatable(genericKey).getString());
    }

    /** Position of the school in {@link #of} (registry, then the rule files), or a large number (0.1.3). */
    public static int order(Set<ResourceLocation> schools, ResourceLocation id) {
        int i = 0;
        for (ResourceLocation s : schools) {
            if (s.equals(id)) return i;
            i++;
        }
        return Integer.MAX_VALUE;
    }

    /**
     * The school's own part of its name: "Fire" from "Fire Spell Power", "Arkane" from "Arkane Zauberkraft", "Feuer" from
     * "Feuer-Zauberkraft". Null if the name does not end with the shared name (Healing: "Healing Power"); such a school
     * is never folded together with the others.
     */
    @Nullable
    public static String shortName(String attributeName) {
        return com.drehverschluss.statscope.core.rules.CorePick.shortName(Texts.stripIcon(attributeName), genericName());
    }
}
