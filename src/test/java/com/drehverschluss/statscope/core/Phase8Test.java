package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.compare.CompareRules.Polarity;
import com.drehverschluss.statscope.core.model.AttributeEntry;
import com.drehverschluss.statscope.core.model.AttributePart;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.StatLines;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.CorePick;
import com.drehverschluss.statscope.core.rules.CoreStatSpec;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** Phase 8 (0.1.1): gems and affixes, core stats of armor, spell schools, enchantments without numbers, rarity word. */
class Phase8Test {
    private static final String[] STYLES = {"hybrid", "diablo", "poe", "vanilla_plus"};

    private static ResourceLocation rl(String s) {
        return ResourceLocation.parse(s);
    }

    private static AttributePart part(AttributePart.Kind kind, String id, double amount, String label) {
        return new AttributePart(kind, rl(id), Operation.ADD_MULTIPLIED_BASE, amount, Component.literal(label), false);
    }

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    private static List<String> rows(HybridView.Result r) {
        List<String> out = new ArrayList<>();
        for (var e : r.elements()) {
            if (e.right().orElse(null) instanceof HybridElement.Row row) {
                StringBuilder sb = new StringBuilder();
                for (HybridElement.Cell c : row.cells()) if (c.text() != null) sb.append(c.text().getString());
                if (!row.right().isEmpty()) {
                    sb.append(" | ");
                    for (HybridElement.Cell c : row.right()) if (c.text() != null) sb.append(c.text().getString());
                }
                out.add(sb.toString());
            }
        }
        return out;
    }

    private static TooltipModel model(String template, List<TooltipLine> lines) {
        return new TooltipModel(template, List.copyOf(lines), false, true);
    }

    // ------------------------------------------------------------------------------------------------ A: base and affix group

    @Test
    void baseLinesOnlyFromDefinitionAndPowerLevel() {
        AttributePart base = new AttributePart(AttributePart.Kind.BASE, rl("minecraft:base_attack_damage"), Operation.ADD_VALUE, 12.5, null, false);
        AttributePart power = new AttributePart(AttributePart.Kind.POWER, rl("dungeon_difficulty:power_boost_chest"), Operation.ADD_VALUE, 8, null, false);
        AttributePart affix = part(AttributePart.Kind.AFFIX, "apotheosis:melee/attribute/intricate_modifier_mainhand_1", 0.313, "Intricate");
        AttributePart gem = part(AttributePart.Kind.GEM, "apotheosis:core/samurai_modifier_mainhand_0", 0.2445, "Flawed Gem of the Samurai");
        // a base line: from the item definition, with affix and gem shares
        assertTrue(new AttributeEntry(rl("minecraft:generic.attack_damage"), "mainhand", null, 30, List.of(base, affix, gem), true, false).hasBase());
        // the power level alone counts as base, also for an attribute the item did not have (max health on armor)
        assertTrue(new AttributeEntry(rl("minecraft:generic.max_health"), "chest", Operation.ADD_VALUE, 8, List.of(power), false, false).hasBase());
        // affix and gem alone: no base line (the affix group shows it, no core stat slot)
        assertFalse(new AttributeEntry(rl("critical_strike:chance"), "mainhand", Operation.ADD_MULTIPLIED_BASE, 0.5575, List.of(affix, gem), true, false).hasBase());
        assertFalse(new AttributeEntry(rl("mrpg_lib:spell_vampire"), "mainhand", Operation.ADD_MULTIPLIED_BASE, 0.0098, List.of(gem), true, false).hasBase());
    }

    @Test
    void affixLineCarriesTheSumOfAffixAndGem() {
        AttributePart affix = part(AttributePart.Kind.AFFIX, "apotheosis:melee/attribute/intricate_modifier_mainhand_1", 0.313, "Intricate");
        AttributePart gem = part(AttributePart.Kind.GEM, "apotheosis:core/samurai_modifier_mainhand_0", 0.2445, "Flawed Gem of the Samurai");
        List<StatLines.GroupLine> lines = StatLines.affixGroup(List.of(affix, gem), true);
        assertEquals(1, lines.size());
        assertFalse(lines.get(0).gemOnly());
        assertEquals(0.5575, lines.get(0).amount(), 1e-9);
        assertEquals(List.of(affix, gem), lines.get(0).parts());
        // on a base attribute the gem stays in the total, the affix line shows the affix alone
        List<StatLines.GroupLine> base = StatLines.affixGroup(List.of(affix, gem), false);
        assertEquals(0.313, base.get(0).amount(), 1e-9);
        // two affixes: the gem goes to the first one only
        AttributePart affix2 = part(AttributePart.Kind.AFFIX, "apotheosis:melee/attribute/other_modifier_mainhand_2", 0.1, "Other");
        List<StatLines.GroupLine> two = StatLines.affixGroup(List.of(affix, affix2, gem), true);
        assertEquals(2, two.size());
        assertEquals(0.5575, two.get(0).amount(), 1e-9);
        assertEquals(0.1, two.get(1).amount(), 1e-9);
    }

    @Test
    void gemAloneGetsItsOwnLine() {
        AttributePart gem = part(AttributePart.Kind.GEM, "apotheosis:core/blood_magic_modifier_mainhand_0", 0.0098, "Cracked Gem of Blood Magic");
        AttributePart gem2 = part(AttributePart.Kind.GEM, "apotheosis:core/blood_magic_modifier_mainhand_1", 0.0098, "Cracked Gem of Blood Magic");
        List<StatLines.GroupLine> lines = StatLines.affixGroup(List.of(gem, gem2), true);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).gemOnly());
        assertEquals(0.0196, lines.get(0).amount(), 1e-9);
        assertTrue(StatLines.affixGroup(List.of(gem), false).isEmpty());
    }

    @Test
    void gemLinesSortLikeAffixLinesAfterTheAffixesOfTheirAttribute() {
        StatLines.AffixGroup crit = new StatLines.AffixGroup("critical_strike:chance", 1, "apotheosis:melee/attribute/intricate", "k", List.of());
        StatLines.AffixGroup gemCrit = new StatLines.AffixGroup("critical_strike:chance", 1, "~gem", "k", List.of());
        StatLines.AffixGroup vampire = new StatLines.AffixGroup("mrpg_lib:spell_vampire", 1, "~gem", "k", List.of());
        StatLines.AffixGroup damage = new StatLines.AffixGroup("minecraft:generic.attack_damage", 0, "apotheosis:melee/attribute/violent", "k", List.of());
        List<StatLines.AffixGroup> sorted = StatLines.sortAffixes(List.of(vampire, gemCrit, crit, damage), List.of("minecraft:generic.attack_damage"));
        assertEquals(List.of(damage, crit, gemCrit, vampire), sorted);
    }

    // ------------------------------------------------------------------------------------------------ A: sockets and comparison

    private static TooltipLine gemLine(String id, String name, String bonus) {
        return TooltipLine.data(Component.literal("● " + name), SectionId.SOCKETS, "apotheosis", "data:socket", Visibility.ALWAYS)
            .withPayload(new Payload.Gem(ItemStack.EMPTY, Component.literal(bonus), Component.literal(name)))
            .withIdent(TooltipLine.Ident.of("gem:" + id, Component.literal(name)));
    }

    @Test
    void socketShowsTheGemNameInEveryStyle() {
        TooltipLine gem = gemLine("apotheosis:core/samurai", "Flawed Gem of the Samurai", "+25% Critical Chance");
        for (String id : STYLES) {
            HybridView.Result r = HybridView.build(model("melee", List.of(gem)), builtIn(id), new HybridView.Options(false, false, null, 200, 2), HybridViewTest.FAKE);
            String all = String.join(" ", rows(r)); // PoE wraps the long untranslated label
            assertTrue(all.contains("Flawed Gem of the Samurai"), id + ": " + all);
            assertFalse(all.contains("+25%"), id + ": " + all);
        }
    }

    @Test
    void gemsCompareWithArrows() {
        TooltipModel hovered = model("melee", List.of(gemLine("apotheosis:core/ballast", "Flawed Gem of Ballast", "+3.5 Attack Damage"),
            gemLine("apotheosis:core/guardian", "Gem of the Guardian", "+5% Lifesteal")));
        TooltipModel equipped = model("melee", List.of(gemLine("apotheosis:core/samurai", "Flawed Gem of the Samurai", "+25% Critical Chance"),
            gemLine("apotheosis:core/guardian", "Perfect Gem of the Guardian", "+15% Lifesteal")));
        CompareResult r = Comparison.compare(hovered, equipped, true, a -> Polarity.HIGHER);
        CompareResult.Mark ballast = r.marks().get("gem:apotheosis:core/ballast");
        assertNotNull(ballast);
        assertEquals(CompareResult.Change.BETTER, ballast.change());
        assertEquals("", ballast.amount());
        assertNull(r.marks().get("gem:apotheosis:core/guardian"), "same gem: no marker");
        assertEquals(1, r.lost().get(SectionId.SOCKETS).size());
        assertEquals(1, r.added());
        assertEquals(1, r.removed());
        // the view: "▲" behind the new gem, "▼ Flawed Gem of the Samurai" as a row of its own
        CompareView cv = new CompareView(CompareView.Mode.INLINE, r, Component.literal("Claymore"), true, List.of());
        HybridView.Result v = HybridView.build(hovered, builtIn("hybrid"), new HybridView.Options(false, false, null, 200, 2, cv), HybridViewTest.FAKE);
        String all = String.join("\n", rows(v));
        assertTrue(all.contains("Flawed Gem of Ballast | ▲"), all);
        assertTrue(all.contains("▼ Flawed Gem of the Samurai"), all);
    }

    @Test
    void gemLinePairsWithTheAffixLineOfTheSameAttribute() {
        TooltipLine gemStat = TooltipLine.data(Component.literal("◇ +1% Spell Vampire"), SectionId.AFFIXES, "statscope", "data:gem_stat", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal("+1%"), Component.literal("Spell Vampire"), Component.literal("+1% Spell Vampire"), false))
            .withIdent(new TooltipLine.Ident("gem_stat:mrpg_lib:spell_vampire|add_multiplied_base", "stat:mrpg_lib:spell_vampire|add_multiplied_base", null));
        TooltipLine affixStat = TooltipLine.data(Component.literal("◆ +3% Spell Vampire"), SectionId.AFFIXES, "statscope", "data:affix_stat", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal("+3%"), Component.literal("Spell Vampire"), Component.literal("+3% Spell Vampire"), false))
            .withIdent(new TooltipLine.Ident("affix_stat:x:y|mrpg_lib:spell_vampire|add_multiplied_base", "stat:mrpg_lib:spell_vampire|add_multiplied_base", null));
        CompareResult r = Comparison.compare(model("melee", List.of(gemStat)), model("melee", List.of(affixStat)), true, a -> Polarity.HIGHER);
        CompareResult.Mark m = r.marks().get("gem_stat:mrpg_lib:spell_vampire|add_multiplied_base");
        assertNotNull(m);
        assertEquals(CompareResult.Change.WORSE, m.change());
        assertEquals("2", m.amount());
    }

    @Test
    void lostOnlyAffixGroupHasItsSeparator() {
        // HALT 1: the hovered claymore has no affix line, the equipped one a gem line: the "lost" line stands in the affix
        // group, with the separator between it and the core stats
        TooltipLine core = TooltipLine.data(Component.literal("16 Attack Damage"), SectionId.CORE, "statscope", "data:core", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal("16"), Component.literal("Attack Damage"), Component.literal("16 Attack Damage"), false))
            .withIdent(TooltipLine.Ident.of("total:minecraft:generic.attack_damage|merged", null));
        TooltipLine gemStat = TooltipLine.data(Component.literal("◇ +25% Critical Hit Chance"), SectionId.AFFIXES, "statscope", "data:gem_stat", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal("+25%"), Component.literal("Critical Hit Chance"), Component.literal("+25% Critical Hit Chance"), false))
            .withIdent(new TooltipLine.Ident("gem_stat:critical_strike:chance|add_multiplied_base", "stat:critical_strike:chance|add_multiplied_base", null));
        TooltipModel hovered = model("melee", List.of(core, gemLine("apotheosis:core/ballast", "Flawed Ballast Gem", "+3.5 Attack Damage")));
        TooltipModel equipped = model("melee", List.of(core, gemStat, gemLine("apotheosis:core/samurai", "Flawed Gem of the Samurai", "+25% Critical Hit Chance")));
        CompareResult r = Comparison.compare(hovered, equipped, true, a -> Polarity.HIGHER);
        assertEquals(1, r.lost().get(SectionId.AFFIXES).size());
        CompareView cv = new CompareView(CompareView.Mode.INLINE, r, Component.literal("Claymore"), true, List.of());
        HybridView.Result v = HybridView.build(hovered, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2, cv), HybridViewTest.FAKE);
        List<Object> kinds = new ArrayList<>();
        for (var e : v.elements()) {
            Object o = e.right().orElse(null);
            if (o instanceof HybridElement.Separator) kinds.add("SEP");
            else if (o instanceof HybridElement.Row row) {
                StringBuilder sb = new StringBuilder();
                for (HybridElement.Cell c : row.cells()) if (c.text() != null) sb.append(c.text().getString());
                kinds.add(sb.toString());
            }
        }
        int lost = -1;
        for (int i = 0; i < kinds.size(); i++) if (kinds.get(i).toString().startsWith("statscope.compare.lost")) lost = i; // the lost line (key untranslated in tests)
        assertTrue(lost > 0, kinds.toString());
        assertEquals("SEP", kinds.get(lost - 1), kinds.toString());
    }

    // ------------------------------------------------------------------------------------------------ B: core stats and schools

    @Test
    void armorAndCasterArmorShareTheirCoreStats() {
        List<String> problems = new ArrayList<>();
        RuleSet rules = TestData.shippedRules(problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(rules.coreStats("armor"), rules.coreStats("caster_armor"));
        List<CoreStatSpec> armor = rules.coreStats("armor");
        assertEquals(4, armor.size());
        assertEquals(List.of(rl("runelessrpg:max_mana"), rl("irons_spellbooks:max_mana"), rl("ars_nouveau:ars_nouveau.perk.max_mana")), armor.get(3).attributes());
        assertTrue(rules.coreStats("caster_weapon").get(0).schools());
        // without power level and mana: armor and toughness only; with both: all four
        Set<ResourceLocation> schools = Set.of(rl("spell_power:arcane"));
        List<CorePick.Candidate> plain = List.of(new CorePick.Candidate(rl("minecraft:generic.armor"), 8, false, 0),
            new CorePick.Candidate(rl("minecraft:generic.armor_toughness"), 3, false, 1), new CorePick.Candidate(rl("spell_power:arcane"), 2, true, 2));
        assertEquals(2, slots(armor, plain, schools).size());
        List<CorePick.Candidate> full = new ArrayList<>(plain);
        full.add(new CorePick.Candidate(rl("minecraft:generic.max_health"), 9, false, 3));
        full.add(new CorePick.Candidate(rl("irons_spellbooks:max_mana"), 25, false, 4));
        List<CorePick.Candidate> picked = slots(armor, full, schools);
        assertEquals(List.of("minecraft:generic.armor", "minecraft:generic.armor_toughness", "minecraft:generic.max_health", "irons_spellbooks:max_mana"),
            picked.stream().map(c -> c.attribute().toString()).toList());
        // a robe without armor: the first slot it has
        assertEquals("spell_power:arcane", slots(List.of(new CoreStatSpec(List.of(rl("minecraft:generic.armor")), CoreStatSpec.Pick.FIRST, false),
            new CoreStatSpec(List.of(rl("spell_power:arcane")), CoreStatSpec.Pick.FIRST, false)), List.of(plain.get(2)), schools).get(0).attribute().toString());
    }

    private static List<CorePick.Candidate> slots(List<CoreStatSpec> specs, List<CorePick.Candidate> cands, Set<ResourceLocation> schools) {
        Set<CorePick.Candidate> taken = new LinkedHashSet<>();
        for (CoreStatSpec s : specs) {
            if (s.schools()) {
                taken.addAll(CorePick.schools(cands, taken, schools));
                continue;
            }
            CorePick.Candidate c = CorePick.pick(s, cands, taken, schools);
            if (c != null) taken.add(c);
        }
        return List.copyOf(taken);
    }

    @Test
    void pickMaxComparesOnlyOneKind() {
        CoreStatSpec spec = new CoreStatSpec(List.of(rl("spell_power:arcane"), rl("spell_power:fire"), rl("runelessrpg:max_mana")), CoreStatSpec.Pick.MAX, false);
        Set<ResourceLocation> schools = Set.of(rl("spell_power:arcane"), rl("spell_power:fire"));
        List<CorePick.Candidate> c = List.of(new CorePick.Candidate(rl("spell_power:arcane"), 2, true, 0),
            new CorePick.Candidate(rl("spell_power:fire"), 3, true, 1), new CorePick.Candidate(rl("runelessrpg:max_mana"), 30, false, 2));
        assertEquals("spell_power:fire", CorePick.pick(spec, c, Set.of(), schools).attribute().toString(), "max mana is not compared with spell power");
        CoreStatSpec mana = new CoreStatSpec(List.of(rl("runelessrpg:max_mana"), rl("spell_power:fire")), CoreStatSpec.Pick.MAX, false);
        assertEquals("runelessrpg:max_mana", CorePick.pick(mana, c, Set.of(), schools).attribute().toString());
    }

    @Test
    void onlyMagicSchoolsCount() {
        assertTrue(CorePick.countsAsSchool("MAGIC", rl("spell_power:arcane")));
        assertTrue(CorePick.countsAsSchool("MAGIC", rl("spell_power:healing")));
        assertTrue(CorePick.countsAsSchool("MAGIC", rl("spell_power:water")));
        assertFalse(CorePick.countsAsSchool("MAGIC", rl("spell_power:generic")));
        // More RPG Library 2.8.4: Fire/Frost Ranged (archery), Rage Melee and Dynamic (melee)
        assertFalse(CorePick.countsAsSchool("ARCHERY", rl("spell_power:fire_ranged")));
        assertFalse(CorePick.countsAsSchool("ARCHERY", rl("spell_power:frost_ranged")));
        assertFalse(CorePick.countsAsSchool("MELEE", rl("spell_power:rage_melee")));
        assertFalse(CorePick.countsAsSchool("MELEE", rl("spell_power:dynamic")));
    }

    @Test
    void schoolNamesWithoutTheSharedName() {
        assertEquals("Fire", CorePick.shortName("Fire Spell Power", "Spell Power"));
        assertEquals("Arkane", CorePick.shortName("Arkane Zauberkraft", "Zauberkraft"));
        assertEquals("Feuer", CorePick.shortName("Feuer-Zauberkraft", "Zauberkraft"));
        assertNull(CorePick.shortName("Healing Power", "Spell Power"));
        assertNull(CorePick.shortName("Heilkraft", "Zauberkraft"));
        assertNull(CorePick.shortName("Spell Power", "Spell Power"));
        assertNull(CorePick.shortName("Fire Spell Power", null));
    }

    @Test
    void schoolsHighestFirstEqualInSchoolOrder() {
        Set<ResourceLocation> schools = new LinkedHashSet<>(List.of(rl("spell_power:healing"), rl("spell_power:fire"), rl("spell_power:water")));
        List<CorePick.Candidate> c = List.of(new CorePick.Candidate(rl("spell_power:healing"), 8, false, 0),
            new CorePick.Candidate(rl("spell_power:water"), 8, true, 1), new CorePick.Candidate(rl("spell_power:fire"), 2, true, 2));
        // HALT 1: equal totals keep the order of the school registry (healing comes before water)
        assertEquals(List.of("spell_power:healing", "spell_power:water", "spell_power:fire"),
            CorePick.schools(c, Set.of(), schools).stream().map(x -> x.attribute().toString()).toList());
    }

    private static TooltipLine school(String value, String school, boolean foldable) {
        String name = foldable ? school + " Spell Power" : school + " Power";
        Payload.Stat s = new Payload.Stat(-1, Component.literal(value), Component.literal(name), Component.literal(value + " " + name), false)
            .withSchool(Component.literal(school), foldable ? Component.literal("Spell Power") : null);
        return TooltipLine.data(Component.literal(value + " " + name), SectionId.CORE, "statscope", "data:core", Visibility.ALWAYS)
            .withPayload(s).withIdent(TooltipLine.Ident.of("total:spell_power:" + school.toLowerCase() + "|add_multiplied_base", null));
    }

    @Test
    void equalSchoolsFoldTogether() {
        TooltipModel m = model("caster_weapon", List.of(school("+5", "Arcane", true), school("+5", "Fire", true), school("+5", "Frost", true),
            school("+5", "Lightning", true)));
        List<String> r = rows(HybridView.build(m, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE));
        assertEquals("+5 Spell Power", r.get(0));
        assertEquals("Arcane · Fire · Frost · Lightning", r.get(1));
        // the shown, rounded number counts (7.85 for every school)
        TooltipModel avatar = model("caster_weapon", List.of(school("+7.85", "Air", true), school("+7.85", "Earth", true), school("+7.85", "Water", true)));
        List<String> a = rows(HybridView.build(avatar, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE));
        assertEquals("+7.85 Spell Power", a.get(0));
    }

    @Test
    void unequalSchoolsVariantA() {
        TooltipModel m = model("caster_weapon", List.of(school("+7", "Fire", true), school("+5", "Arcane", true), school("+5", "Frost", true),
            school("+5", "Lightning", true)));
        List<String> r = rows(HybridView.build(m, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE));
        assertEquals("+7 Fire Spell Power", r.get(0));
        assertEquals("+5 Spell Power: Arcane · Frost · Lightning", r.get(1));
        // property (PoE) and line (Vanilla+)
        String poe = String.join("\n", rows(HybridView.build(m, builtIn("poe"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE)));
        assertTrue(poe.contains("Spell Power: +5") && poe.contains("Arcane · Frost · Lightning"), poe);
        String vp = String.join("\n", rows(HybridView.build(m, builtIn("vanilla_plus"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE)));
        assertTrue(vp.contains("+5 Spell Power: Arcane · Frost · Lightning"), vp);
    }

    @Test
    void healingStaysOnItsOwn() {
        // Siren's Holy Staff: registry order, Healing Power never folded (HALT 1)
        TooltipModel m = model("caster_weapon", List.of(school("+8", "Healing", false), school("+8", "Water", true)));
        List<String> r = rows(HybridView.build(m, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE));
        assertEquals("+8 Healing Power", r.get(0));
        assertTrue(r.get(1).contains("+8 Water Spell Power"), r.toString());
        // a group of equal schools is found even if Healing stands between them
        TooltipModel mixed = model("caster_weapon", List.of(school("+5", "Arcane", true), school("+5", "Healing", false), school("+5", "Fire", true)));
        List<String> x = rows(HybridView.build(mixed, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE));
        assertEquals("+5 Spell Power", x.get(0));
        assertEquals("Arcane · Fire", x.get(1));
        assertTrue(x.get(2).contains("+5 Healing Power"), x.toString());
    }

    @Test
    void schoolsResolveWithInfoKeyAndComparison() {
        TooltipModel m = model("caster_weapon", List.of(school("+5", "Arcane", true), school("+5", "Fire", true)));
        String ctrl = String.join("\n", rows(HybridView.build(m, builtIn("hybrid"), new HybridView.Options(false, true, null, 300, 2), HybridViewTest.FAKE)));
        assertFalse(ctrl.contains("+5 Spell Power"), ctrl);
        assertTrue(ctrl.contains("+5 Fire Spell Power"), ctrl);
        CompareResult res = Comparison.compare(m, model("caster_weapon", List.of(school("+5", "Arcane", true))), true, a -> Polarity.HIGHER);
        CompareView cv = new CompareView(CompareView.Mode.INLINE, res, Component.literal("Staff"), true, List.of());
        String cmp = String.join("\n", rows(HybridView.build(m, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2, cv), HybridViewTest.FAKE)));
        assertFalse(cmp.contains("+5 Spell Power"), cmp);
        assertNotNull(res.marks().get("total:spell_power:fire|add_multiplied_base"), "the fire school is new against the equipped staff");
    }

    // ------------------------------------------------------------------------------------------------ C: enchantments

    private static TooltipLine enchant(String name, int level, String value) {
        return TooltipLine.data(Component.literal(name), SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, Component.literal(name), value == null ? null : Component.literal(value)))
            .withIdent(TooltipLine.Ident.of("ench:minecraft:sharpness", Component.literal(name), level));
    }

    @Test
    void enchantmentLineWithoutNumberComparesTheLevel() {
        TooltipModel h = model("melee", List.of(enchant("Sharpness V", 5, null)));
        TooltipModel e = model("melee", List.of(enchant("Sharpness III", 3, null)));
        CompareResult r = Comparison.compare(h, e, true, a -> Polarity.HIGHER);
        CompareResult.Mark m = r.marks().get("ench:minecraft:sharpness");
        assertEquals(CompareResult.Change.BETTER, m.change());
        assertEquals("2", m.amount());
        String all = String.join("\n", rows(HybridView.build(h, builtIn("hybrid"), new HybridView.Options(false, false, null, 300, 2), HybridViewTest.FAKE)));
        assertEquals("Sharpness V", all.strip());
        // with the info key the line has its number and the number counts
        TooltipModel hc = model("melee", List.of(enchant("Sharpness V", 5, "+39.13% Attack Damage")));
        TooltipModel ec = model("melee", List.of(enchant("Sharpness III", 3, "+24% Attack Damage")));
        CompareResult rc = Comparison.compare(hc, ec, true, a -> Polarity.HIGHER);
        assertEquals("15.1%", rc.marks().get("ench:minecraft:sharpness").amount());
        // curses: less is better
        TooltipLine curse = TooltipLine.data(Component.literal("Curse II"), SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, Component.literal("Curse II"), null)).withIdent(TooltipLine.Ident.of("curse:x:y", null, 2));
        TooltipLine curse1 = TooltipLine.data(Component.literal("Curse I"), SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, Component.literal("Curse I"), null)).withIdent(TooltipLine.Ident.of("curse:x:y", null, 1));
        assertEquals(CompareResult.Change.WORSE, Comparison.compare(model("melee", List.of(curse)), model("melee", List.of(curse1)), true,
            a -> Polarity.HIGHER).marks().get("curse:x:y").change());
    }
}
