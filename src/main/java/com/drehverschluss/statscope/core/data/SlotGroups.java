package com.drehverschluss.statscope.core.data;

import com.google.common.collect.Multimap;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * Reads the attribute modifiers of an item slot by slot (Curios). A slot whose read throws is reported and left out,
 * the other slots still count: on a multiplayer client with Accessories' compat layer a Curios slot the client cannot
 * map ("head") throws (phase 6, dedicated server), and that must not switch off the whole integration.
 */
public final class SlotGroups {
    private SlotGroups() {}

    /** Reads the modifiers of one slot. */
    public interface Reader {
        Multimap<Holder<Attribute>, AttributeModifier> read(String slot);
    }

    /** Is told about a slot that was left out. */
    public interface Skipped {
        void skipped(String slot, RuntimeException e);
    }

    /** Receives the modifiers of a slot that has some. */
    public interface Sink {
        void slot(String slot, Multimap<Holder<Attribute>, AttributeModifier> modifiers);
    }

    public static void read(Iterable<String> slots, Reader reader, Skipped skipped, Sink sink) {
        for (String slot : slots) {
            Multimap<Holder<Attribute>, AttributeModifier> mods;
            try {
                mods = reader.read(slot);
            } catch (RuntimeException e) {
                skipped.skipped(slot, e);
                continue;
            }
            if (mods != null && !mods.isEmpty()) sink.slot(slot, mods);
        }
    }
}
