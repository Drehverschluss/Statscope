package com.drehverschluss.statscope.compat.spellpower;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.rules.CorePick;
import net.minecraft.resources.ResourceLocation;
import net.spell_power.api.SpellSchool;
import net.spell_power.api.SpellSchools;

/**
 * Spell Power (0.1.1, concept 15.9): the spell schools from its registry instead of a fixed list. Only schools of the
 * magic archetype count; More RPG Library registers schools of other archetypes in the same registry (Fire/Frost Ranged
 * as archery, Rage Melee and Dynamic as melee, checked in mrpg-lib 2.8.4), and those use attack or ranged damage as
 * their power. The generic school ("Spell Power" for every school) is not a school of its own; its name is the shared
 * name of the schools.
 */
public final class SpellPowerCompat implements CompatProvider {
    @Override
    public String id() {
        return "spell_power";
    }

    @Override
    public void spellSchools(SchoolSink sink) {
        String genericKey = SpellSchools.GENERIC.getAttributeEntry() != null ? SpellSchools.GENERIC.getAttributeEntry().value().getDescriptionId() : null;
        for (SpellSchool s : SpellSchools.all()) {
            if (!CorePick.countsAsSchool(s.archetype.name(), s.id) || s.getAttributeEntry() == null) continue;
            ResourceLocation attr = s.getAttributeEntry().unwrapKey().map(k -> k.location()).orElse(null);
            if (attr != null) sink.school(attr, genericKey);
        }
    }
}
