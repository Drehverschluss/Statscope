package com.drehverschluss.statscope.core;

import com.drehverschluss.statscope.core.rules.RuleSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** Test data: tooltip lines from the phase 1 dumps (component trees only) and the shipped rule files. */
public final class TestData {
    /** Stands in for Apotheosis' socket component, which replaces the raw marker in GatherComponents. */
    public record FakeSocket() implements TooltipComponent {}

    public static final String[] RULE_FILES = {"00_base.json", "10_apotheosis.json", "20_spell_engine.json", "30_mods.json", "40_enchantments.json", "50_compare.json"};

    private TestData() {}

    public static JsonElement json(String resource) {
        try (InputStream in = TestData.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("missing test resource " + resource);
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(r);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Tooltip elements of a dump without the name (index 0); the raw socket marker becomes a {@link FakeSocket}. */
    public static List<Either<FormattedText, TooltipComponent>> elements(String dump) {
        JsonObject o = json("/statscope/dumps/" + dump + ".json").getAsJsonObject();
        JsonArray lines = o.getAsJsonArray("lines");
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            Component c = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, lines.get(i)).getOrThrow();
            if (c.getString().equals("APOTH_SOCKET_MARKER")) out.add(Either.right(new FakeSocket()));
            else out.add(Either.left(c));
        }
        return out;
    }

    /** One shipped rule file. */
    public static JsonElement ruleFile(String name) {
        return json("/assets/statscope/statscope/rules/" + name);
    }

    /** The shipped rules plus a test rule for {@link FakeSocket}. */
    public static RuleSet shippedRules(List<String> problems) {
        RuleSet.Builder b = new RuleSet.Builder();
        for (String f : RULE_FILES) b.add(f, json("/assets/statscope/statscope/rules/" + f), problems::add);
        JsonObject extra = JsonParser.parseString("""
            { "format": 1, "line_rules": [ { "id": "test_sockets", "match": { "component_class": "%s" }, "section": "sockets" } ] }
            """.formatted(FakeSocket.class.getName())).getAsJsonObject();
        b.add("test", extra, problems::add);
        return b.build();
    }
}
