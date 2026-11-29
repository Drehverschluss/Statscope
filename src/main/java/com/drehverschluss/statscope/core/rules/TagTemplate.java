package com.drehverschluss.statscope.core.rules;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

/** Item tag → template, checked in file order ("categories.tags"). */
public record TagTemplate(ResourceLocation tag, String template) {
    public static final Codec<TagTemplate> CODEC = RecordCodecBuilder.create(i -> i.group(
        ResourceLocation.CODEC.fieldOf("tag").forGetter(TagTemplate::tag),
        Codec.STRING.fieldOf("template").forGetter(TagTemplate::template)
    ).apply(i, TagTemplate::new));
}
