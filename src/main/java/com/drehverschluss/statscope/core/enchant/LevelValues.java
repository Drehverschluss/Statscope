package com.drehverschluss.statscope.core.enchant;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

/**
 * Evaluates a level based value of an enchantment (vanilla {@code LevelBasedValue}) from its JSON form, with the same
 * float arithmetic as vanilla: a plain number (constant), {@code linear}, {@code clamped}, {@code fraction},
 * {@code levels_squared}, {@code lookup}. Unknown types give null (no number, concept 2 "keine erfundenen Zahlen").
 */
public final class LevelValues {
    private LevelValues() {}

    @Nullable
    public static Float eval(@Nullable JsonElement v, int level) {
        if (v == null || v.isJsonNull()) return null;
        if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) return v.getAsFloat();
        if (!v.isJsonObject()) return null;
        JsonObject o = v.getAsJsonObject();
        String type = type(o);
        try {
            switch (type) {
                case "linear" -> {
                    float base = o.get("base").getAsFloat(), per = o.get("per_level_above_first").getAsFloat();
                    return base + per * (level - 1);
                }
                case "clamped" -> {
                    Float x = eval(o.get("value"), level);
                    if (x == null) return null;
                    float min = o.get("min").getAsFloat(), max = o.get("max").getAsFloat();
                    return x < min ? min : Math.min(x, max);
                }
                case "fraction" -> {
                    Float n = eval(o.get("numerator"), level), d = eval(o.get("denominator"), level);
                    if (n == null || d == null) return null;
                    return d == 0F ? 0F : n / d;
                }
                case "levels_squared" -> {
                    return (float) (level * level) + o.get("added").getAsFloat();
                }
                case "lookup" -> {
                    JsonArray values = o.getAsJsonArray("values");
                    return level <= values.size() ? values.get(level - 1).getAsFloat() : eval(o.get("fallback"), level);
                }
                default -> {
                    return null;
                }
            }
        } catch (RuntimeException e) {
            return null; // malformed value: no number
        }
    }

    /** Type without the default namespace ("minecraft:linear" → "linear"). */
    static String type(JsonObject o) {
        String t = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
        return t.startsWith("minecraft:") ? t.substring("minecraft:".length()) : t;
    }
}
