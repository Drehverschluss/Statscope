package com.drehverschluss.statscope.core.data;

import com.drehverschluss.statscope.core.model.AttributePart;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.google.common.collect.Multimap;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.Nullable;

/**
 * An optional integration. Implementations live in {@code com.drehverschluss.statscope.compat.<mod>} and are only
 * loaded (by class name) when their mod is present. Every call is guarded: an exception switches off this integration
 * only, its lines then stay in the tooltip through the key rules or "Other".
 */
public interface CompatProvider {
    /** Short id for log lines and the dump, e.g. "apotheosis". */
    String id();

    /** Category key of the item in this mod (e.g. Apotheosis "apotheosis:melee_weapon"), or null. */
    @Nullable
    default String category(ItemStack stack) {
        return null;
    }

    /** Tells which attribute modifiers of the item belong to affixes, gems or the power level. */
    default void describeModifiers(ItemStack stack, StyleDef style, ModifierSink sink) {}

    /** Modifier ids this mod hides from the attribute lines that Statscope counts anyway (Apotheosis gems). */
    default void exemptSkippedIds(ItemStack stack, Consumer<ResourceLocation> out) {}

    /** Adds lines built from item data. */
    default void contribute(ItemStack stack, DataContext ctx, DataOutput out) {}

    /**
     * Item kind for the type line ("Claymore", concept 3.4), or null. Integrations are asked in their load order; the
     * first answer counts.
     */
    @Nullable
    default Component itemKind(ItemStack stack) {
        return null;
    }

    /**
     * Slots of this integration the hovered item fits (Curios: the ring slots for a ring), with what is in them, in slot
     * order; empty slots are reported with an empty stack (phase 4, comparison partners).
     */
    default void equippedSlots(ItemStack hovered, Player player, SlotSink sink) {}

    /** Receives equipped slots. */
    interface SlotSink {
        /**
         * @param slotName readable slot name ("Ring")
         */
        void slot(String slotId, int index, Component slotName, ItemStack stack);
    }

    /**
     * Width a tooltip renderer draws left of the tooltip of this item besides the tooltip itself (Tooltip Overhaul: the
     * item preview panel), so a tooltip placed next to it keeps clear; 0 if none.
     */
    default int sidePanelWidth(ItemStack stack) {
        return 0;
    }

    /**
     * A tooltip is drawn inside another one (the equipped item next to the hovered one, phase 4): {@code true} before,
     * {@code false} after. Tooltip renderers can keep their state for the outer tooltip (Tooltip Overhaul: pinning).
     */
    default void nestedTooltip(boolean begin) {}

    /**
     * Another mod shows its own comparison on the same key (Apotheosis): a short note for the log, or null.
     *
     * @param ourKey Statscope's compare key as saved in options.txt ("key.keyboard.left.shift")
     */
    @Nullable
    default String compareConflict(String ourKey) {
        return null;
    }

    /**
     * Spell schools of this mod (0.1.1, concept 15.9): Spell Power's registry, only magic schools, without the generic one.
     * Called once after loading and after each reload.
     */
    default void spellSchools(SchoolSink sink) {}

    /** Receives spell schools. */
    interface SchoolSink {
        /**
         * @param attribute  the school's power attribute ("spell_power:fire")
         * @param genericKey translation key of the name all schools share ("Spell Power"), or null
         */
        void school(ResourceLocation attribute, @Nullable String genericKey);
    }

    /** Attribute modifiers the item gives outside the vanilla slot groups (Curios slots). */
    default void attributeGroups(ItemStack stack, Player player, GroupSink sink) {}

    /**
     * Extra width in front of the title (index 0) that a tooltip renderer adds, or -1 if this integration does not draw
     * tooltips. Tooltip Overhaul: icon width plus gap.
     */
    default int headerInset(ItemStack stack) {
        return -1;
    }

    /**
     * The roll rarity of the item as a word in its color (Apotheosis: "Mythic"), for the style field
     * {@code apotheosis_rarity_word} (0.1.1), or null.
     */
    @Nullable
    default Component rarityWord(ItemStack stack) {
        return null;
    }

    /** A line the tooltip renderer draws under the title in the same indent (Tooltip Overhaul's rating), or null. */
    @Nullable
    default Component headerExtra(ItemStack stack) {
        return null;
    }

    /**
     * Better Combat weapon data of the item (attack range, range bonus, two-handed), or null (concept 14.3).
     */
    @Nullable
    default WeaponRange weaponRange(ItemStack stack) {
        return null;
    }

    /**
     * Enchantment levels this mod adds through NeoForge's {@code GetEnchantmentLevelEvent} (Apotheosis gems and
     * affixes), one call per source and enchantment, for the info key ("V + 2 Endersurge").
     */
    default void enchantmentLevels(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup, LevelSink sink) {}

    /** Receives added enchantment levels. */
    interface LevelSink {
        void level(Holder<Enchantment> enchantment, int added, Component source);
    }

    /**
     * Weapon data of Better Combat.
     *
     * @param attackRange fixed attack range, 0 = none
     * @param rangeBonus  range bonus on top of the player's range
     * @param hasAttacks  the weapon has attacks (Better Combat only then shows a range)
     */
    record WeaponRange(double attackRange, double rangeBonus, boolean twoHanded, boolean hasAttacks) {}

    /** Receives attribute groups outside the vanilla slot groups. */
    interface GroupSink {
        /**
         * @param id        group id for the model, e.g. "curios:ring"
         * @param slotName  readable slot name for the type line ("Ring")
         * @param modifiers modifiers of the group
         * @param source    data source that is active when the group produced lines (its text lines are then replaced)
         */
        void group(String id, Component slotName, Multimap<Holder<Attribute>, AttributeModifier> modifiers, String source);
    }

    /** Receives modifier descriptions. */
    interface ModifierSink {
        /**
         * @param idPrefix  modifier ids starting with this belong to the part (an exact id works too)
         * @param label     name for the breakdown (affix name, gem name)
         * @param star      affix rolled above its maximum
         * @param info      extra line for the info key (range and roll), or null
         */
        void part(AttributePart.Kind kind, String idPrefix, @Nullable Component label, boolean star, @Nullable Component info);
    }
}
