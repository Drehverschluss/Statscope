package com.drehverschluss.statscope.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.SlotGroups;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.google.common.collect.LinkedListMultimap;
import com.google.common.collect.Multimap;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import org.junit.jupiter.api.Test;

/**
 * Phase 9 (0.1.2): gem bonuses on jewelry. Apotheosis' gem modifiers on a curio come through Curios' modifier event, not
 * through {@code forEachModifier}; they must count as "the gem has an attribute" (no extra effect line) and give the
 * socket's info text. The Curios slots are stood in for by group sources like the ones {@code CuriosCompat} reports.
 */
class Phase9Test {
    private static final String WELLSPRING = "apotheosis:core/wellspring";
    private static final String TYRANNICAL = "apotheosis:core/tyrannical";
    private static final String GRAVELORD = "apotheosis:core/gravelord";
    private static final String SOCKET_0 = WELLSPRING + "_modifier_necklace_0";
    private static final String SOCKET_1 = TYRANNICAL + "_modifier_necklace_1";

    private static final StyleDef STYLE = StyleDef.parse("test.json", JsonParser.parseString("{\"format\":1}"), s -> {});

    private static AttributeModifier mod(String id, double amount, Operation op) {
        return new AttributeModifier(ResourceLocation.parse(id), amount, op);
    }

    /** What the necklace slot of the amulet from the pack gives through Curios (item stats, Wellspring, Tyrannical). */
    private static Multimap<Holder<Attribute>, AttributeModifier> amulet() {
        Multimap<Holder<Attribute>, AttributeModifier> m = LinkedListMultimap.create();
        m.put(Attributes.MAX_HEALTH, mod("jewelry:unique_tank_necklace_health", 6, Operation.ADD_VALUE));
        m.put(Attributes.ARMOR_TOUGHNESS, mod("jewelry:unique_tank_necklace_toughness", 1, Operation.ADD_VALUE));
        m.put(Attributes.MAX_HEALTH, mod(SOCKET_0, 6, Operation.ADD_VALUE)); // stands in for runelessrpg:max_mana
        m.put(Attributes.LUCK, mod(SOCKET_1 + "_0", -1, Operation.ADD_VALUE)); // multi_attribute: one salt per attribute
        m.put(Attributes.MOVEMENT_SPEED, mod(SOCKET_1 + "_1", 0.025, Operation.ADD_MULTIPLIED_BASE));
        return m;
    }

    /** A group source like CuriosCompat.attributeGroups for these slots. */
    private static Consumer<CompatProvider.GroupSink> curios(List<String> slots, SlotGroups.Reader reader, List<String> skipped) {
        return sink -> SlotGroups.read(slots, reader, (slot, e) -> skipped.add(slot),
            (slot, mods) -> sink.group("curios:" + slot, Component.literal(slot), mods, "curios:attributes"));
    }

    private static ModifierAmounts necklace() {
        return ModifierAmounts.of(ItemStack.EMPTY, List.of(curios(List.of("necklace"), s -> amulet(), new ArrayList<>())));
    }

    @Test
    void curioModifiersCountAsGemAttribute() {
        ModifierAmounts mods = necklace();
        assertTrue(mods.any(WELLSPRING + "_modifier_"));
        assertTrue(mods.any(TYRANNICAL + "_modifier_"));
        assertFalse(mods.gemNeedsEffectLine(WELLSPRING, Component.literal("+6 Max Mana")), "no second line for Wellspring");
        assertFalse(mods.gemNeedsEffectLine(TYRANNICAL, Component.literal("+2.5% Experience Gained and -1 Luck")), "no second line for Tyrannical");
    }

    @Test
    void bonusWithoutAttributeOnCurioStaysAnEffectLine() {
        // Gem of the Gravelord on a ring: apotheosis:mob_effect, no modifier at all
        ModifierAmounts mods = necklace();
        assertTrue(mods.gemNeedsEffectLine(GRAVELORD, Component.literal("Inflicts Wither on hit")));
        assertFalse(mods.gemNeedsEffectLine(GRAVELORD, Component.literal(" ")), "an empty bonus gives no line");
    }

    @Test
    void infoKeyOnCurioShowsTheValueWithoutWear() {
        ModifierAmounts mods = necklace();
        Component bonus = Component.literal("BONUS TEXT");
        Component info = mods.socketInfo(SOCKET_0, bonus, TooltipFlag.NORMAL, STYLE);
        assertNotEquals(bonus.getString(), info.getString(), "the socket's own modifier, not the bonus text");
        assertTrue(info.getString().startsWith("+6"), info.getString());
        assertFalse(info.getString().contains("statscope.wear"), "Afterwear does not scale Curios modifiers");
        // both modifiers of a multi_attribute gem, in item order
        String two = mods.socketInfo(SOCKET_1, bonus, TooltipFlag.NORMAL, STYLE).getString();
        assertTrue(two.startsWith("-1") && two.contains(" · +2.5"), two);
        // nominal = effective for every curio modifier
        for (ModifierAmounts.Entry e : mods.entries()) assertEquals(e.effective().amount(), e.nominal());
    }

    @Test
    void sameModifierInTwoSlotsCountsOnce() {
        ModifierAmounts mods = ModifierAmounts.of(ItemStack.EMPTY, List.of(curios(List.of("ring", "ring_2"), s -> amulet(), new ArrayList<>())));
        assertEquals(5, mods.entries().size());
        assertEquals(1, mods.matching(SOCKET_0).size());
    }

    @Test
    void itemWithoutCuriosIsUnchanged() {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        List<ResourceLocation> vanilla = new ArrayList<>();
        for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) sword.forEachModifier(g, (a, m) -> { if (!vanilla.contains(m.id())) vanilla.add(m.id()); });
        assertFalse(vanilla.isEmpty());
        ModifierAmounts plain = ModifierAmounts.of(sword, List.of());
        ModifierAmounts noPlayer = ModifierAmounts.of(sword, List.of(new CompatProvider() {
            @Override
            public String id() {
                return "curios";
            }

            @Override
            public void attributeGroups(ItemStack stack, net.minecraft.world.entity.player.Player player, GroupSink sink) {
                throw new AssertionError("no integration slots without a player");
            }
        }), null);
        for (ModifierAmounts mods : List.of(plain, noPlayer)) {
            assertEquals(vanilla, mods.entries().stream().map(e -> e.effective().id()).toList());
            for (ModifierAmounts.Entry e : mods.entries()) assertEquals(e.effective().amount(), e.nominal());
        }
        // a gem without a modifier on a weapon (Combatant: durability) keeps its effect line, the info is its bonus
        Component bonus = Component.literal("+10% Durability");
        assertTrue(plain.gemNeedsEffectLine("apotheosis:core/combatant", bonus));
        assertSame(bonus, plain.socketInfo("apotheosis:core/combatant_modifier_mainhand_0", bonus, TooltipFlag.NORMAL, STYLE));
    }

    @Test
    void skippedSlotDoesNotThrow() {
        List<String> skipped = new ArrayList<>();
        // Accessories' compat layer on a multiplayer client: "head" cannot be mapped and throws, "necklace" still counts
        Consumer<CompatProvider.GroupSink> source = curios(List.of("head", "necklace"), slot -> {
            if (slot.equals("head")) throw new IllegalStateException("no accessories slot for head");
            return amulet();
        }, skipped);
        ModifierAmounts mods = assertDoesNotThrow(() -> ModifierAmounts.of(ItemStack.EMPTY, List.of(source)));
        assertEquals(List.of("head"), skipped);
        assertFalse(mods.gemNeedsEffectLine(WELLSPRING, Component.literal("+6 Max Mana")));
    }

    @Test
    void failingSourceAddsNothingAndDoesNotThrow() {
        Consumer<CompatProvider.GroupSink> broken = sink -> {
            sink.group("curios:necklace", Component.literal("necklace"), amulet(), "curios:attributes");
            throw new IllegalStateException("half way");
        };
        ModifierAmounts mods = assertDoesNotThrow(() -> ModifierAmounts.of(ItemStack.EMPTY, List.of(broken)));
        assertTrue(mods.entries().isEmpty(), "a half read source adds nothing");
    }
}
