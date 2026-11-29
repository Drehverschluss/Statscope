package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.CoreStatSpec;
import com.drehverschluss.statscope.core.rules.LineRule;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Parsers for rule and style files: valid files load, faulty entries are logged and skipped. */
class ParserTest {
    @Test
    void shippedRulesLoad() {
        List<String> problems = new ArrayList<>();
        RuleSet rules = TestData.shippedRules(problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals("melee", rules.templateForApotheosisCategory("apotheosis:melee_weapon"));
        assertEquals("caster_armor", rules.casterTemplate("armor"));
        assertEquals(SectionId.RESISTANCES, rules.affixSection("apotheosis:damage_reduction", "ability"));
        assertEquals(SectionId.LEGENDARY, rules.affixSection("apotheosis:cleaving", "ability"));
        assertEquals(SectionId.EFFECTS, rules.affixSection(null, "basic_effect"));
        assertTrue(rules.coreStats("jewelry").isEmpty(), "jewelry has no core stat since phase 6.5");
        assertTrue(rules.coreStats("tool").isEmpty());
        assertTrue(rules.size() > 30);
    }

    @Test
    void faultyRuleEntriesAreSkipped() {
        List<String> problems = new ArrayList<>();
        RuleSet rules = new RuleSet.Builder().add("bad.json", JsonParser.parseString("""
            { "format": 1,
              "categories": { "apotheosis": { "apotheosis:bow": "ranged", "apotheosis:shield": 5 },
                              "tags": [ { "tag": "c:tools/bow", "template": "ranged" }, { "tag": "not a tag!", "template": "x" } ] },
              "core_stats": { "melee": [ { "attributes": ["minecraft:generic.attack_damage"] }, { "pick": "max" }, { "attributes": ["Bad Id"] } ] },
              "affix_sections": { "affix_types": { "stat": "affixes", "ability": "nowhere" } },
              "line_rules": [
                { "id": "ok", "match": { "key": "a.b" }, "section": "footer", "visibility": "ctrl" },
                { "match": { "key": "no.id" }, "section": "footer" },
                { "id": "bad_regex", "match": { "key_pattern": "([" }, "section": "footer" },
                { "id": "bad_section", "match": { "key": "x" }, "section": "attic" },
                { "id": "no_match", "section": "footer" },
                { "id": "no_section", "match": { "key": "y" } }
              ] }
            """), problems::add).build();
        assertEquals("ranged", rules.templateForApotheosisCategory("apotheosis:bow"));
        assertNull(rules.templateForApotheosisCategory("apotheosis:shield"));
        assertEquals(1, rules.tags().size());
        assertEquals(1, rules.coreStats("melee").size());
        assertEquals(SectionId.AFFIXES, rules.affixSection(null, "stat"));
        assertNull(rules.affixSection(null, "ability"));
        assertEquals(1, rules.lineRules().size());
        LineRule ok = rules.lineRules().get(0);
        assertEquals(Visibility.CTRL, ok.visibility());
        assertEquals(SectionId.FOOTER, ok.sectionFor("melee"));
        // shield, tag, 2 core stats, ability, 5 rules
        assertEquals(10, problems.size(), problems.toString());
        assertTrue(problems.stream().allMatch(p -> p.startsWith("bad.json")));
    }

    @Test
    void laterFilesOverrideAndDisable() {
        List<String> problems = new ArrayList<>();
        RuleSet.Builder b = new RuleSet.Builder();
        b.add("a", JsonParser.parseString("""
            { "format": 1, "line_rules": [ { "id": "r1", "match": { "key": "k1" }, "section": "footer" },
                                            { "id": "r2", "match": { "key": "k2" }, "section": "footer" } ] }"""), problems::add);
        b.add("b", JsonParser.parseString("""
            { "format": 1, "line_rules": [ { "id": "r1", "match": { "key": "k1" }, "section": "other", "visibility": "always" },
                                            { "id": "r2", "disabled": true } ] }"""), problems::add);
        RuleSet rules = b.build();
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(1, rules.lineRules().size());
        assertEquals(SectionId.OTHER, rules.lineRules().get(0).sectionFor("melee"));
    }

    @Test
    void missingFormatIsReported() {
        List<String> problems = new ArrayList<>();
        new RuleSet.Builder().add("f", JsonParser.parseString("{ \"line_rules\": [] }"), problems::add);
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("format"));
    }

    @Test
    void shippedStyleLoads() {
        List<String> problems = new ArrayList<>();
        StyleDef s = StyleDef.parse("hybrid.json", TestData.json("/assets/statscope/statscope/styles/hybrid.json"), problems::add);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals("Hybrid", s.name());
        assertEquals(15, s.sections().size());
        assertEquals(SectionId.TYPE, s.orderedSections().get(0).id());
        assertEquals(StyleDef.Align.CENTER, s.section(SectionId.TYPE).align());
        assertEquals(TextColor.fromRgb(0x8888FF), s.colors().improved());
        assertTrue(s.footer().keyHint());
        assertEquals("never", s.apotheosisRarityWord());
    }

    @Test
    void faultyStyleFieldsFallBack() {
        List<String> problems = new ArrayList<>();
        StyleDef s = StyleDef.parse("bad.json", JsonParser.parseString("""
            { "format": 1, "name": "Bad",
              "sections": [ { "id": "core" }, { "id": "attic" }, { "visible": false } ],
              "colors": { "improved": "not a color" },
              "footer": { "key_hint": false } }
            """), problems::add);
        assertEquals("Bad", s.name());
        assertEquals(1, s.sections().size());
        // unlisted sections follow in default order
        assertEquals(SectionId.CORE, s.orderedSections().get(0).id());
        assertEquals(SectionId.values().length, s.orderedSections().size());
        assertEquals(StyleDef.Colors.DEFAULT, s.colors());
        assertTrue(!s.footer().keyHint());
        assertEquals(3, problems.size(), problems.toString());
    }

    @Test
    void coreStatNeedsSomething() {
        assertTrue(CoreStatSpec.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, JsonParser.parseString("{}")).error().isPresent());
        CoreStatSpec s = CoreStatSpec.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
            JsonParser.parseString("{ \"attributes\": [\"spell_power:arcane\"], \"pick\": \"max\" }")).getOrThrow();
        assertEquals(CoreStatSpec.Pick.MAX, s.pick());
        assertNotNull(s.attributes().contains(ResourceLocation.parse("spell_power:arcane")));
    }
}
