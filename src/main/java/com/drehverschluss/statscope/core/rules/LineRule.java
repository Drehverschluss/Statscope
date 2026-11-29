package com.drehverschluss.statscope.core.rules;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.Visibility;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Assigns tooltip lines of other mods to a section (rule file, "line_rules").
 *
 * <pre>
 * { "id": "enchantment_description", "source": "enchdesc",
 *   "match": { "key_pattern": "^enchantment\\..+\\.(desc|description|info)(\\.\\d+)?$", "scope": "tree" },
 *   "section": "enchantments", "visibility": "ctrl", "priority": 20 }
 * </pre>
 *
 * @param source           mod id the line comes from (only for the dump)
 * @param sectionByTemplate section per equipment template, overrides {@code section}
 * @param priority         higher wins; on equal priority a match on the outer key beats a match deeper in the tree
 * @param order            sort key inside the section (lines are sorted stably, data lines use 0)
 * @param replacedBy       data source id; if Statscope built that data for the item, the line is replaced (dropped)
 * @param join             joined into the first line of the section (type line)
 * @param drop             always removed (e.g. Statscope's own marker)
 * @param block            take the following unrecognized lines along until the next empty or recognized line
 * @param disabled         removes a rule with the same id from an earlier file
 */
public record LineRule(String id, Optional<String> source, Match match, Optional<SectionId> section,
                       Map<String, SectionId> sectionByTemplate, Visibility visibility, int priority, int order,
                       Optional<String> replacedBy, boolean join, boolean drop, Optional<Block> block, boolean disabled) {

    public static final Codec<Pattern> PATTERN = Codec.STRING.comapFlatMap(s -> {
        try {
            return DataResult.success(Pattern.compile(s));
        } catch (PatternSyntaxException e) {
            return DataResult.error(() -> "Invalid pattern '" + s + "': " + e.getDescription());
        }
    }, Pattern::pattern);

    public enum Scope {
        OUTER, TREE, ANY;

        public static final Codec<Scope> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown scope: " + s);
            }
        }, s -> s.name().toLowerCase(Locale.ROOT));
    }

    /** Style condition (any node of the line's component tree may match). */
    public record StyleMatch(Optional<TextColor> color, Optional<ResourceLocation> font, Optional<Boolean> bold, Optional<Boolean> italic) {
        public static final Codec<StyleMatch> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("color").forGetter(StyleMatch::color),
            ResourceLocation.CODEC.optionalFieldOf("font").forGetter(StyleMatch::font),
            Codec.BOOL.optionalFieldOf("bold").forGetter(StyleMatch::bold),
            Codec.BOOL.optionalFieldOf("italic").forGetter(StyleMatch::italic)
        ).apply(i, StyleMatch::new));
    }

    /**
     * What a line must look like. Key conditions are checked against the outer translation key, against every key in
     * the component tree, or both ({@code scope}).
     */
    public record Match(Optional<String> key, Optional<String> keyPrefix, Optional<Pattern> keyPattern, Scope scope,
                        Optional<Pattern> outerKeyPattern, Optional<String> componentClass, Optional<StyleMatch> style,
                        Optional<Pattern> literalPattern) {
        public static final Codec<Match> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("key").forGetter(Match::key),
            Codec.STRING.optionalFieldOf("key_prefix").forGetter(Match::keyPrefix),
            PATTERN.optionalFieldOf("key_pattern").forGetter(Match::keyPattern),
            Scope.CODEC.optionalFieldOf("scope", Scope.ANY).forGetter(Match::scope),
            PATTERN.optionalFieldOf("outer_key_pattern").forGetter(Match::outerKeyPattern),
            Codec.STRING.optionalFieldOf("component_class").forGetter(Match::componentClass),
            StyleMatch.CODEC.optionalFieldOf("style").forGetter(Match::style),
            PATTERN.optionalFieldOf("literal_pattern").forGetter(Match::literalPattern)
        ).apply(i, Match::new));

        public boolean hasKeyCondition() {
            return key.isPresent() || keyPrefix.isPresent() || keyPattern.isPresent() || outerKeyPattern.isPresent();
        }

        /** Extra condition on the outer key (e.g. "inside Apotheosis' star prefix"), independent of {@code scope}. */
        public boolean outerMatches(@Nullable String outer) {
            return outerKeyPattern.isEmpty() || outer != null && outerKeyPattern.get().matcher(outer).find();
        }

        /** A pure style rule (no key and no class): checked only after keys and blocks. */
        public boolean isStyleOnly() {
            return !hasKeyCondition() && componentClass.isEmpty();
        }

        public boolean keyMatches(String k) {
            if (key.isPresent() && !key.get().equals(k)) return false;
            if (keyPrefix.isPresent() && !k.startsWith(keyPrefix.get())) return false;
            return keyPattern.isEmpty() || keyPattern.get().matcher(k).find();
        }
    }

    /**
     * Block behaviour: section and visibility of the lines taken along (default: same as the rule).
     * {@code keyed_visibility} applies to taken lines that still contain a translation key, {@code visibility} to the
     * others (e.g. set pieces with item keys only with Ctrl, a bonus line rebuilt as plain literal always).
     */
    public record Block(Optional<Visibility> visibility, Optional<SectionId> section, Optional<Visibility> keyedVisibility) {
        public static final Codec<Block> CODEC = RecordCodecBuilder.create(i -> i.group(
            Visibility.CODEC.optionalFieldOf("visibility").forGetter(Block::visibility),
            SectionId.CODEC.optionalFieldOf("section").forGetter(Block::section),
            Visibility.CODEC.optionalFieldOf("keyed_visibility").forGetter(Block::keyedVisibility)
        ).apply(i, Block::new));
    }

    public static final Codec<LineRule> CODEC = RecordCodecBuilder.<LineRule>create(i -> i.group(
        Codec.STRING.fieldOf("id").forGetter(LineRule::id),
        Codec.STRING.optionalFieldOf("source").forGetter(LineRule::source),
        Match.CODEC.optionalFieldOf("match", new Match(Optional.empty(), Optional.empty(), Optional.empty(), Scope.ANY,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty())).forGetter(LineRule::match),
        SectionId.CODEC.optionalFieldOf("section").forGetter(LineRule::section),
        Codec.unboundedMap(Codec.STRING, SectionId.CODEC).optionalFieldOf("section_by_template", Map.of()).forGetter(LineRule::sectionByTemplate),
        Visibility.CODEC.optionalFieldOf("visibility", Visibility.ALWAYS).forGetter(LineRule::visibility),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(LineRule::priority),
        Codec.INT.optionalFieldOf("order", 0).forGetter(LineRule::order),
        Codec.STRING.optionalFieldOf("replaced_by").forGetter(LineRule::replacedBy),
        Codec.BOOL.optionalFieldOf("join", false).forGetter(LineRule::join),
        Codec.BOOL.optionalFieldOf("drop", false).forGetter(LineRule::drop),
        Block.CODEC.optionalFieldOf("block").forGetter(LineRule::block),
        Codec.BOOL.optionalFieldOf("disabled", false).forGetter(LineRule::disabled)
    ).apply(i, LineRule::new)).validate(LineRule::validate);

    private static DataResult<LineRule> validate(LineRule r) {
        if (r.disabled) return DataResult.success(r);
        Match m = r.match;
        if (!m.hasKeyCondition() && m.componentClass.isEmpty() && m.style.isEmpty() && m.literalPattern.isEmpty()) {
            return DataResult.error(() -> "Rule " + r.id + " has no match condition");
        }
        if (r.section.isEmpty() && !r.drop) return DataResult.error(() -> "Rule " + r.id + " needs a section or \"drop\": true");
        return DataResult.success(r);
    }

    /** Section for an item template. */
    @Nullable
    public SectionId sectionFor(String template) {
        SectionId s = sectionByTemplate.get(template);
        return s != null ? s : section.orElse(null);
    }

    public String sourceOr(String fallback) {
        return source.orElse(fallback);
    }
}
