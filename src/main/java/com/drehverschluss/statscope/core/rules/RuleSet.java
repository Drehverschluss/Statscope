package com.drehverschluss.statscope.core.rules;

import com.drehverschluss.statscope.core.compare.CompareRules;
import com.drehverschluss.statscope.core.enchant.EnchantRules;
import com.drehverschluss.statscope.core.model.SectionId;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * All rules from the rule files, merged in load order (built-in resources, resource packs, then
 * {@code config/statscope/rules/}). Later files override earlier ones: maps by key, tag entries by tag, core stats by
 * template, line rules by id ({@code "disabled": true} removes a rule).
 *
 * <p>File format ({@code "format": 1}), every part optional:
 * <pre>
 * { "format": 1,
 *   "categories": { "apotheosis": { "apotheosis:melee_weapon": "melee" },
 *                   "tags": [ { "tag": "c:tools/shield", "template": "shield" } ],
 *                   "caster": { "school_attributes": ["spell_power:arcane"], "exclude_school_attributes": [],
 *                               "upgrade": { "melee": "caster_weapon" } } },
 *   "core_stats": { "melee": [ { "attributes": ["minecraft:generic.attack_damage"] } ] },
 *   "affix_sections": { "codec_types": { "apotheosis:damage_reduction": "resistances" },
 *                       "affix_types": { "stat": "affixes" } },
 *   "line_rules": [ … see {@link LineRule} … ],
 *   "enchantment_effects": …, "enchantment_conditions": [ … ], "enchantments": … see {@link EnchantRules} }
 * </pre>
 */
public final class RuleSet {
    public static final int FORMAT = 1;
    public static final RuleSet EMPTY = new Builder().build();

    private final Map<String, String> apotheosisCategories;
    private final List<TagTemplate> tags;
    private final Set<ResourceLocation> schoolAttributes;
    private final Set<ResourceLocation> schoolExclude;
    private final Map<String, String> casterUpgrade;
    private final Map<String, List<CoreStatSpec>> coreStats;
    private final Map<String, SectionId> codecSections;
    private final Map<String, SectionId> affixTypeSections;
    private final List<LineRule> lineRules;
    private final List<LineRule> styleRules;
    /** Line rules by id, and the file each one comes from (debug key, phase 5). */
    private final Map<String, LineRule> rulesById;
    private final Map<String, String> ruleFiles;
    private final EnchantRules enchantRules;
    private final CompareRules compareRules;

    private RuleSet(Builder b) {
        this.apotheosisCategories = Map.copyOf(b.apotheosisCategories);
        this.tags = List.copyOf(b.tags.values());
        this.schoolAttributes = Set.copyOf(b.schoolAttributes);
        this.schoolExclude = Set.copyOf(b.schoolExclude);
        this.casterUpgrade = Map.copyOf(b.casterUpgrade);
        this.coreStats = Map.copyOf(b.coreStats);
        this.codecSections = Map.copyOf(b.codecSections);
        this.affixTypeSections = Map.copyOf(b.affixTypeSections);
        List<LineRule> key = new ArrayList<>(), style = new ArrayList<>();
        for (LineRule r : b.lineRules.values()) (r.match().isStyleOnly() ? style : key).add(r);
        this.lineRules = Collections.unmodifiableList(key);
        this.styleRules = Collections.unmodifiableList(style);
        this.rulesById = Map.copyOf(b.lineRules);
        this.ruleFiles = Map.copyOf(b.ruleFiles);
        this.enchantRules = new EnchantRules(Map.copyOf(b.enchantEffects), List.copyOf(b.enchantConditions.values()), Map.copyOf(b.enchantOverrides));
        this.compareRules = new CompareRules(Map.copyOf(b.partners), Map.copyOf(b.polarity));
    }

    /** Comparison rules (phase 4, concept 6). */
    public CompareRules compare() {
        return compareRules;
    }

    /** Enchantment rules (concept 14.1). */
    public EnchantRules enchantments() {
        return enchantRules;
    }

    @Nullable
    public String templateForApotheosisCategory(String categoryKey) {
        return apotheosisCategories.get(categoryKey);
    }

    public List<TagTemplate> tags() {
        return tags;
    }

    /**
     * Spell school attributes from the rule files. Since 0.1.1 the schools of Spell Power are found on their own (only
     * magic schools, not {@code generic}); this list adds schools without Spell Power.
     */
    public Set<ResourceLocation> schoolAttributes() {
        return schoolAttributes;
    }

    /** School attributes that do not count as a spell school even if Spell Power registers them (0.1.1). */
    public Set<ResourceLocation> schoolExclude() {
        return schoolExclude;
    }

    /** Template used when the item gives a spell school (e.g. melee → caster_weapon), or the template itself. */
    public String casterTemplate(String template) {
        return casterUpgrade.getOrDefault(template, template);
    }

    public List<CoreStatSpec> coreStats(String template) {
        return coreStats.getOrDefault(template, List.of());
    }

    /** Section of an Apotheosis affix: first by codec type, then by affix_type (concept 4.1). */
    @Nullable
    public SectionId affixSection(@Nullable String codecType, @Nullable String affixType) {
        if (codecType != null && codecSections.containsKey(codecType)) return codecSections.get(codecType);
        return affixType == null ? null : affixTypeSections.get(affixType);
    }

    /** Key and class rules. */
    public List<LineRule> lineRules() {
        return lineRules;
    }

    /** Style-only rules (checked after keys and blocks). */
    /** The line rule with this id, or null. */
    @Nullable
    public LineRule rule(String id) {
        return rulesById.get(id);
    }

    /** File the line rule with this id comes from (resource location or "config/statscope/rules/…"), or null. */
    @Nullable
    public String fileOf(String id) {
        return ruleFiles.get(id);
    }

    public List<LineRule> styleRules() {
        return styleRules;
    }

    public int size() {
        return lineRules.size() + styleRules.size();
    }

    // ------------------------------------------------------------------------------------------------ parsing

    public static final class Builder {
        private final Map<String, String> apotheosisCategories = new LinkedHashMap<>();
        private final Map<ResourceLocation, TagTemplate> tags = new LinkedHashMap<>();
        private final Set<ResourceLocation> schoolAttributes = new java.util.LinkedHashSet<>();
        private final Set<ResourceLocation> schoolExclude = new java.util.LinkedHashSet<>();
        private final Map<String, String> casterUpgrade = new LinkedHashMap<>();
        private final Map<String, List<CoreStatSpec>> coreStats = new LinkedHashMap<>();
        private final Map<String, SectionId> codecSections = new LinkedHashMap<>();
        private final Map<String, SectionId> affixTypeSections = new LinkedHashMap<>();
        private final Map<String, LineRule> lineRules = new LinkedHashMap<>();
        private final Map<String, String> ruleFiles = new java.util.HashMap<>();
        private final Map<String, EnchantRules.Category> enchantEffects = new LinkedHashMap<>();
        private final Map<String, EnchantRules.ConditionRule> enchantConditions = new LinkedHashMap<>();
        private final Map<String, EnchantRules.Override> enchantOverrides = new LinkedHashMap<>();
        private final Map<String, CompareRules.PartnerRule> partners = new LinkedHashMap<>();
        private final Map<String, CompareRules.Polarity> polarity = new LinkedHashMap<>();
        private int files, errors;

        public int files() {
            return files;
        }

        public int errors() {
            return errors;
        }

        /**
         * Adds one rule file. Faulty entries are reported through {@code log} and skipped; the rest of the file counts.
         *
         * @param name file name for the messages
         */
        public Builder add(String name, JsonElement json, Consumer<String> log) {
            files++;
            if (!json.isJsonObject()) {
                error(log, name, "", "file is not a JSON object");
                return this;
            }
            JsonObject o = json.getAsJsonObject();
            checkFormat(name, o, log);
            if (o.has("categories")) categories(name, o.get("categories"), log);
            if (o.has("core_stats")) coreStats(name, o.get("core_stats"), log);
            if (o.has("affix_sections")) affixSections(name, o.get("affix_sections"), log);
            if (o.has("line_rules")) lineRules(name, o.get("line_rules"), log);
            if (o.has("compare")) compare(name, o.get("compare"), log);
            if (o.has("enchantment_effects")) {
                stringMap(name, "enchantment_effects", o.get("enchantment_effects"), log, (k, v) ->
                    decode(name, "enchantment_effects." + k, EnchantRules.Category.CODEC, new com.google.gson.JsonPrimitive(v), log)
                        .ifPresent(c -> enchantEffects.put(k, c)));
            }
            if (o.has("enchantment_conditions")) {
                forEach(name, "enchantment_conditions", o.get("enchantment_conditions"), log, (path, el) ->
                    decode(name, path, EnchantRules.ConditionRule.CODEC, el, log).ifPresent(r -> {
                        enchantConditions.remove(r.id());
                        if (!r.disabled()) enchantConditions.put(r.id(), r);
                    }));
            }
            if (o.has("enchantments")) {
                if (!o.get("enchantments").isJsonObject()) {
                    error(log, name, "enchantments", "not an object");
                } else {
                    for (Map.Entry<String, JsonElement> en : o.getAsJsonObject("enchantments").entrySet()) {
                        decode(name, "enchantments." + en.getKey(), EnchantRules.Override.CODEC, en.getValue(), log).ifPresent(ov -> {
                            enchantOverrides.remove(en.getKey());
                            if (!ov.disabled()) enchantOverrides.put(en.getKey(), ov);
                        });
                    }
                }
            }
            return this;
        }

        public RuleSet build() {
            return new RuleSet(this);
        }

        private void checkFormat(String name, JsonObject o, Consumer<String> log) {
            if (!o.has("format")) {
                log.accept(name + ": no \"format\" field, reading as format " + FORMAT);
            } else if (!o.get("format").isJsonPrimitive() || o.get("format").getAsInt() != FORMAT) {
                log.accept(name + ": unknown format " + o.get("format") + ", reading as format " + FORMAT);
            }
        }

        private void categories(String name, JsonElement e, Consumer<String> log) {
            if (!e.isJsonObject()) {
                error(log, name, "categories", "not an object");
                return;
            }
            JsonObject c = e.getAsJsonObject();
            if (c.has("apotheosis")) stringMap(name, "categories.apotheosis", c.get("apotheosis"), log, apotheosisCategories::put);
            if (c.has("tags")) {
                forEach(name, "categories.tags", c.get("tags"), log, (path, el) -> decode(name, path, TagTemplate.CODEC, el, log)
                    .ifPresent(t -> {
                        tags.remove(t.tag());
                        tags.put(t.tag(), t);
                    }));
            }
            if (c.has("caster")) {
                JsonElement ce = c.get("caster");
                if (!ce.isJsonObject()) {
                    error(log, name, "categories.caster", "not an object");
                } else {
                    JsonObject co = ce.getAsJsonObject();
                    if (co.has("school_attributes")) {
                        schoolAttributes.clear();
                        forEach(name, "categories.caster.school_attributes", co.get("school_attributes"), log,
                            (path, el) -> decode(name, path, ResourceLocation.CODEC, el, log).ifPresent(schoolAttributes::add));
                    }
                    if (co.has("exclude_school_attributes")) {
                        schoolExclude.clear();
                        forEach(name, "categories.caster.exclude_school_attributes", co.get("exclude_school_attributes"), log,
                            (path, el) -> decode(name, path, ResourceLocation.CODEC, el, log).ifPresent(schoolExclude::add));
                    }
                    if (co.has("upgrade")) stringMap(name, "categories.caster.upgrade", co.get("upgrade"), log, casterUpgrade::put);
                }
            }
        }

        private void coreStats(String name, JsonElement e, Consumer<String> log) {
            if (!e.isJsonObject()) {
                error(log, name, "core_stats", "not an object");
                return;
            }
            for (Map.Entry<String, JsonElement> t : e.getAsJsonObject().entrySet()) {
                List<CoreStatSpec> list = new ArrayList<>();
                forEach(name, "core_stats." + t.getKey(), t.getValue(), log,
                    (path, el) -> decode(name, path, CoreStatSpec.CODEC, el, log).ifPresent(list::add));
                coreStats.put(t.getKey(), List.copyOf(list));
            }
        }

        private void affixSections(String name, JsonElement e, Consumer<String> log) {
            if (!e.isJsonObject()) {
                error(log, name, "affix_sections", "not an object");
                return;
            }
            JsonObject a = e.getAsJsonObject();
            for (String part : List.of("codec_types", "affix_types")) {
                if (!a.has(part)) continue;
                Map<String, SectionId> target = part.equals("codec_types") ? codecSections : affixTypeSections;
                stringMap(name, "affix_sections." + part, a.get(part), log, (k, v) -> {
                    SectionId s = SectionId.byId(v);
                    if (s == null) error(log, name, "affix_sections." + part + "." + k, "unknown section " + v);
                    else target.put(k, s);
                });
            }
        }

        private void compare(String name, JsonElement e, Consumer<String> log) {
            if (!e.isJsonObject()) {
                error(log, name, "compare", "not an object");
                return;
            }
            JsonObject c = e.getAsJsonObject();
            if (c.has("partners")) {
                if (!c.get("partners").isJsonObject()) {
                    error(log, name, "compare.partners", "not an object");
                } else {
                    for (Map.Entry<String, JsonElement> en : c.getAsJsonObject("partners").entrySet()) {
                        decode(name, "compare.partners." + en.getKey(), CompareRules.PartnerRule.CODEC, en.getValue(), log)
                            .ifPresent(r -> partners.put(en.getKey(), r));
                    }
                }
            }
            if (c.has("polarity")) {
                stringMap(name, "compare.polarity", c.get("polarity"), log, (k, v) ->
                    decode(name, "compare.polarity." + k, CompareRules.Polarity.CODEC, new com.google.gson.JsonPrimitive(v), log)
                        .ifPresent(p -> polarity.put(k, p)));
            }
        }

        private void lineRules(String name, JsonElement e, Consumer<String> log) {
            forEach(name, "line_rules", e, log, (path, el) -> decode(name, path, LineRule.CODEC, el, log).ifPresent(r -> {
                lineRules.remove(r.id());
                ruleFiles.remove(r.id());
                if (!r.disabled()) {
                    lineRules.put(r.id(), r);
                    ruleFiles.put(r.id(), name);
                }
            }));
        }

        private <T> Optional<T> decode(String name, String path, Codec<T> codec, JsonElement el, Consumer<String> log) {
            DataResult<T> r = codec.parse(JsonOps.INSTANCE, el);
            if (r.error().isPresent()) {
                error(log, name, path, r.error().get().message());
                return Optional.empty();
            }
            return r.result();
        }

        private void forEach(String name, String path, JsonElement e, Consumer<String> log, java.util.function.BiConsumer<String, JsonElement> each) {
            if (!e.isJsonArray()) {
                error(log, name, path, "not a list");
                return;
            }
            JsonArray arr = e.getAsJsonArray();
            for (int i = 0; i < arr.size(); i++) each.accept(path + "[" + i + "]", arr.get(i));
        }

        private void stringMap(String name, String path, JsonElement e, Consumer<String> log, java.util.function.BiConsumer<String, String> put) {
            if (!e.isJsonObject()) {
                error(log, name, path, "not an object");
                return;
            }
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
                if (en.getValue().isJsonPrimitive() && en.getValue().getAsJsonPrimitive().isString()) put.accept(en.getKey(), en.getValue().getAsString());
                else error(log, name, path + "." + en.getKey(), "not a string");
            }
        }

        private void error(Consumer<String> log, String name, String path, String msg) {
            errors++;
            log.accept(name + (path.isEmpty() ? "" : " at " + path) + ": " + msg + " (entry skipped)");
        }
    }
}
