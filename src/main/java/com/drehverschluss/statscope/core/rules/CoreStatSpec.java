package com.drehverschluss.statscope.core.rules;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/**
 * One core stat slot of a template (concept 3.1, rule file "core_stats").
 *
 * <pre>{ "attributes": ["spell_power:arcane", "spell_power:fire"], "pick": "max" }</pre>
 *
 * @param attributes     candidates; only attributes the item really has are shown
 * @param pick           FIRST = first candidate the item has, MAX = largest total of all candidates
 * @param firstAttribute jewelry rule: the first attribute of the item definition (fallback: largest percent value,
 *                       then largest flat value)
 */
public record CoreStatSpec(List<ResourceLocation> attributes, Pick pick, boolean firstAttribute) {
    public enum Pick {
        FIRST, MAX;

        public static final Codec<Pick> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown pick: " + s);
            }
        }, p -> p.name().toLowerCase(Locale.ROOT));
    }

    public static final Codec<CoreStatSpec> CODEC = RecordCodecBuilder.<CoreStatSpec>create(i -> i.group(
        ResourceLocation.CODEC.listOf().optionalFieldOf("attributes", List.of()).forGetter(CoreStatSpec::attributes),
        Pick.CODEC.optionalFieldOf("pick", Pick.FIRST).forGetter(CoreStatSpec::pick),
        Codec.BOOL.optionalFieldOf("first_attribute", false).forGetter(CoreStatSpec::firstAttribute)
    ).apply(i, CoreStatSpec::new)).validate(s -> s.attributes.isEmpty() && !s.firstAttribute
        ? DataResult.error(() -> "Core stat needs \"attributes\" or \"first_attribute\": true") : DataResult.success(s));
}
