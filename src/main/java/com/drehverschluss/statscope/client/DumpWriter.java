package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.ClientTooltipFlag;

/**
 * {@code /statscope dump}: writes the tooltip of the item in the main hand to {@code config/statscope/dumps/} as JSON and
 * readable text: item string for /give, every original line (component tree with keys, arguments and styles, JSON),
 * the GatherComponents list, attribute modifiers, data components, and Statscope's assignment of every line
 * (section, rule, origin, visibility, drop reason) plus the data lines.
 */
public final class DumpWriter {
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private DumpWriter() {}

    /** @return the written .txt file */
    static Path dump(ItemStack stack) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        RegistryAccess ra = mc.level.registryAccess();
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        net.minecraft.world.item.TooltipFlag base = mc.options.advancedItemTooltips ? net.minecraft.world.item.TooltipFlag.Default.ADVANCED
            : net.minecraft.world.item.TooltipFlag.Default.NORMAL;
        // 1. original tooltip, Statscope out of the way
        List<Component> original;
        List<Either<FormattedText, TooltipComponent>> originalGather;
        TooltipHandler.bypass = true;
        try {
            original = stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(mc.level), mc.player, ClientTooltipFlag.of(base));
            TooltipHandler.lastBypassElements = null;
            ClientHooks.gatherTooltipComponents(stack, original, stack.getTooltipImage(), 0, sw, sh, mc.font);
            originalGather = TooltipHandler.lastBypassElements == null ? List.of() : TooltipHandler.lastBypassElements;
        } finally {
            TooltipHandler.bypass = false;
        }
        // 2. the real path with Statscope
        TooltipHandler.lastBuilt = null;
        List<Component> lines = stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(mc.level), mc.player, ClientTooltipFlag.of(base));
        ClientHooks.gatherTooltipComponents(stack, lines, stack.getTooltipImage(), 0, sw, sh, mc.font);
        TooltipHandler.Built built = TooltipHandler.lastBuilt;
        EquipmentDetector.Equipment eq = EquipmentDetector.detect(stack);

        JsonObject o = new JsonObject();
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        o.addProperty("item", itemString(stack, ra));
        o.addProperty("giveCommand", "/give @s " + itemString(stack, ra));
        o.addProperty("language", mc.options.languageCode);
        o.addProperty("style", RulesLoader.styleId());
        o.addProperty("equipment", eq == null ? "none (tooltip left as it is)" : eq.template() + " via " + eq.via());
        JsonArray compat = new JsonArray();
        CompatManager.describe().forEach(compat::add);
        o.add("integrations", compat);
        o.add("originalLines", lines(original, ra));
        o.add("originalGather", elements(originalGather, ra));
        o.add("statscopeLinesBeforeGather", lines(lines, ra));
        if (built != null) {
            o.addProperty("template", built.model().template());
            o.addProperty("attributesTakenOver", built.model().attributesTakenOver());
            o.addProperty("playerDependent", built.model().playerDependent());
            o.add("assignment", assignment(built.model()));
            o.add("output", elements(built.elements(), ra));
        }
        o.add("attributeModifiers", attributeData(stack));
        o.add("components", components(stack, ra));

        Path dir = RulesLoader.configDir().resolve("dumps");
        Files.createDirectories(dir);
        String name = id.replace(':', '_').replace('/', '_') + "_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Files.writeString(dir.resolve(name + ".json"), GSON.toJson(o), StandardCharsets.UTF_8);
        Path txt = dir.resolve(name + ".txt");
        Files.writeString(txt, readable(o), StandardCharsets.UTF_8);
        return txt;
    }

    private static JsonArray assignment(TooltipModel m) {
        JsonArray arr = new JsonArray();
        for (TooltipLine l : m.lines()) {
            JsonObject o = new JsonObject();
            o.addProperty("originalIndex", l.originalIndex());
            o.addProperty("text", l.plain());
            o.addProperty("section", l.section().id());
            o.addProperty("rule", l.ruleId());
            o.addProperty("origin", l.origin().name());
            o.addProperty("source", l.source());
            o.addProperty("visibility", l.visibility().id());
            if (l.join()) o.addProperty("join", true);
            if (l.drop() != null) o.addProperty("drop", l.drop().name());
            if (l.attribute() != null) {
                JsonObject a = new JsonObject();
                a.addProperty("attribute", l.attribute().attribute().toString());
                a.addProperty("slot", l.attribute().slotGroup());
                a.addProperty("operation", l.attribute().operation() == null ? "merged base" : l.attribute().operation().getSerializedName());
                a.addProperty("total", l.attribute().total());
                a.addProperty("improved", l.attribute().improved());
                a.addProperty("star", l.attribute().star());
                JsonArray parts = new JsonArray();
                l.attribute().parts().forEach(p -> parts.add(p.kind() + " " + p.operation().getSerializedName() + " " + p.amount() + " id=" + p.modifierId()
                    + (p.label() == null ? "" : " label=" + p.label().getString()) + (p.star() ? " star" : "")));
                a.add("parts", parts);
                o.add("attribute", a);
            }
            arr.add(o);
        }
        return arr;
    }

    // ------------------------------------------------------------------------------------------------ component trees

    static JsonObject tree(Component c) {
        JsonObject o = new JsonObject();
        ComponentContents cc = c.getContents();
        if (cc instanceof TranslatableContents t) {
            o.addProperty("type", "translatable");
            o.addProperty("key", t.getKey());
            JsonArray args = new JsonArray();
            for (Object a : t.getArgs()) {
                if (a instanceof Component ac) args.add(tree(ac));
                else args.add(new JsonPrimitive(String.valueOf(a)));
            }
            if (!args.isEmpty()) o.add("args", args);
        } else if (cc instanceof PlainTextContents p) {
            o.addProperty("type", "literal");
            o.addProperty("text", p.text());
        } else if (cc instanceof KeybindContents k) {
            o.addProperty("type", "keybind");
            o.addProperty("key", k.getName());
        } else {
            o.addProperty("type", "other");
            o.addProperty("class", cc.getClass().getName());
        }
        Style s = c.getStyle();
        if (!s.isEmpty()) {
            try {
                o.add("style", Style.Serializer.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow());
            } catch (Exception e) {
                o.addProperty("style", s.toString());
            }
        }
        if (!c.getSiblings().isEmpty()) {
            JsonArray sib = new JsonArray();
            for (Component x : c.getSiblings()) sib.add(tree(x));
            o.add("siblings", sib);
        }
        return o;
    }

    static String shortTree(JsonObject o) {
        StringBuilder sb = new StringBuilder();
        switch (o.get("type").getAsString()) {
            case "translatable" -> {
                sb.append("T:").append(o.get("key").getAsString());
                if (o.has("args")) {
                    sb.append("(");
                    boolean first = true;
                    for (JsonElement a : o.getAsJsonArray("args")) {
                        if (!first) sb.append(", ");
                        first = false;
                        sb.append(a.isJsonObject() ? shortTree(a.getAsJsonObject()) : "\"" + a.getAsString() + "\"");
                    }
                    sb.append(")");
                }
            }
            case "literal" -> sb.append("L:\"").append(o.get("text").getAsString()).append("\"");
            case "keybind" -> sb.append("K:").append(o.get("key").getAsString());
            default -> sb.append("?").append(o.get("class").getAsString());
        }
        if (o.has("style")) sb.append(" ").append(o.get("style").toString());
        if (o.has("siblings")) {
            sb.append(" +[");
            boolean first = true;
            for (JsonElement x : o.getAsJsonArray("siblings")) {
                if (!first) sb.append(" | ");
                first = false;
                sb.append(shortTree(x.getAsJsonObject()));
            }
            sb.append("]");
        }
        return sb.toString();
    }

    private static JsonArray lines(List<Component> lines, RegistryAccess ra) {
        JsonArray arr = new JsonArray();
        for (int i = 0; i < lines.size(); i++) {
            Component c = lines.get(i);
            JsonObject o = new JsonObject();
            o.addProperty("index", i);
            o.addProperty("text", c.getString());
            o.add("tree", tree(c));
            try {
                o.add("json", ComponentSerialization.CODEC.encodeStart(ra.createSerializationContext(JsonOps.INSTANCE), c).getOrThrow());
            } catch (Exception e) {
                o.addProperty("json", "ERROR " + e);
            }
            arr.add(o);
        }
        return arr;
    }

    private static JsonArray elements(List<Either<FormattedText, TooltipComponent>> list, RegistryAccess ra) {
        JsonArray arr = new JsonArray();
        for (int i = 0; i < list.size(); i++) {
            Either<FormattedText, TooltipComponent> e = list.get(i);
            JsonObject o = new JsonObject();
            o.addProperty("index", i);
            if (e.left().isPresent()) {
                FormattedText t = e.left().get();
                o.addProperty("kind", "text");
                o.addProperty("text", t.getString());
                if (t instanceof Component c) o.add("tree", tree(c));
            } else {
                o.addProperty("kind", "component");
                o.addProperty("class", e.right().get().getClass().getName());
            }
            arr.add(o);
        }
        return arr;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static String itemString(ItemStack st, RegistryAccess ra) {
        StringBuilder sb = new StringBuilder(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
        DataComponentPatch patch = st.getComponentsPatch();
        RegistryOps<Tag> ops = ra.createSerializationContext(NbtOps.INSTANCE);
        List<String> parts = new ArrayList<>();
        for (Map.Entry<DataComponentType<?>, Optional<?>> e : patch.entrySet()) {
            String cid = String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey()));
            if (e.getValue().isEmpty()) {
                parts.add("!" + cid);
                continue;
            }
            Codec codec = e.getKey().codec();
            if (codec == null) continue;
            try {
                parts.add(cid + "=" + codec.encodeStart(ops, e.getValue().get()).getOrThrow());
            } catch (Exception ex) {
                parts.add("#error:" + cid);
            }
        }
        if (!parts.isEmpty()) sb.append("[").append(String.join(",", parts)).append("]");
        if (st.getCount() != 1) sb.append(" ").append(st.getCount());
        return sb.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JsonObject components(ItemStack st, RegistryAccess ra) {
        JsonObject o = new JsonObject();
        RegistryOps<JsonElement> ops = ra.createSerializationContext(JsonOps.INSTANCE);
        for (TypedDataComponent<?> tc : st.getComponents()) {
            String cid = String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(tc.type()));
            Codec codec = tc.type().codec();
            JsonElement v;
            try {
                v = codec == null ? new JsonPrimitive("(no codec) " + tc.value()) : (JsonElement) codec.encodeStart(ops, tc.value()).getOrThrow();
            } catch (Exception ex) {
                v = new JsonPrimitive("(error) " + tc.value());
            }
            o.add(cid, v);
        }
        return o;
    }

    private static JsonObject attributeData(ItemStack st) {
        JsonObject o = new JsonObject();
        o.add("component", modifiers(st.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)));
        o.add("effective", modifiers(st.getAttributeModifiers()));
        // defaults of the item: the prototype component and the item's own defaults (armor keeps them outside the component)
        o.add("prototype", modifiers(st.getPrototype().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)));
        o.add("itemDefault", modifiers(st.getItem().getDefaultAttributeModifiers(st.getItem().getDefaultInstance())));
        return o;
    }

    private static JsonArray modifiers(ItemAttributeModifiers mods) {
        JsonArray arr = new JsonArray();
        for (ItemAttributeModifiers.Entry e : mods.modifiers()) {
            JsonObject o = new JsonObject();
            o.addProperty("attribute", e.attribute().unwrapKey().map(k -> k.location().toString()).orElse("?"));
            o.addProperty("id", e.modifier().id().toString());
            o.addProperty("amount", e.modifier().amount());
            o.addProperty("operation", e.modifier().operation().getSerializedName());
            o.addProperty("slot", e.slot().getSerializedName());
            arr.add(o);
        }
        return arr;
    }

    private static String readable(JsonObject o) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Statscope dump  (lang=").append(o.get("language").getAsString()).append(", style=").append(o.get("style").getAsString()).append(")\n");
        sb.append("give: ").append(o.get("giveCommand").getAsString()).append("\n");
        sb.append("equipment: ").append(o.get("equipment").getAsString()).append("\n");
        sb.append("integrations: ").append(o.get("integrations")).append("\n\n");
        sb.append("## Original lines (Statscope off)\n");
        for (JsonElement e : o.getAsJsonArray("originalLines")) {
            JsonObject l = e.getAsJsonObject();
            sb.append(String.format("%2d | %s%n   | %s%n", l.get("index").getAsInt(), l.get("text").getAsString(), shortTree(l.getAsJsonObject("tree"))));
        }
        sb.append("\n## Original GatherComponents list\n");
        for (JsonElement e : o.getAsJsonArray("originalGather")) sb.append(element(e.getAsJsonObject()));
        if (o.has("assignment")) {
            sb.append("\n## Assignment (template=").append(o.get("template").getAsString()).append(", attributesTakenOver=")
                .append(o.get("attributesTakenOver").getAsBoolean()).append(", playerDependent=").append(o.get("playerDependent").getAsBoolean()).append(")\n");
            sb.append("orig | section      | origin  | vis     | rule                              | drop     | text\n");
            for (JsonElement e : o.getAsJsonArray("assignment")) {
                JsonObject a = e.getAsJsonObject();
                sb.append(String.format("%4s | %-12s | %-7s | %-7s | %-33s | %-8s | %s%n", a.get("originalIndex").getAsInt() < 0 ? "data" : a.get("originalIndex").getAsString(),
                    a.get("section").getAsString(), a.get("origin").getAsString(), a.get("visibility").getAsString(), a.get("rule").getAsString(),
                    a.has("drop") ? a.get("drop").getAsString() : "", a.get("text").getAsString()));
                if (a.has("attribute")) {
                    JsonObject at = a.getAsJsonObject("attribute");
                    sb.append("     |   ").append(at.get("attribute").getAsString()).append(" ").append(at.get("operation").getAsString()).append(" total=")
                        .append(at.get("total").getAsDouble()).append(" improved=").append(at.get("improved").getAsBoolean()).append("\n");
                    for (JsonElement p : at.getAsJsonArray("parts")) sb.append("     |     ").append(p.getAsString()).append("\n");
                }
            }
            sb.append("\n## Statscope output (after index 0)\n");
            for (JsonElement e : o.getAsJsonArray("output")) sb.append(element(e.getAsJsonObject()));
        }
        sb.append("\n## Attribute modifiers\n");
        JsonObject am = o.getAsJsonObject("attributeModifiers");
        for (String k : List.of("component", "effective")) {
            sb.append(k).append(":\n");
            for (JsonElement e : am.getAsJsonArray(k)) {
                JsonObject m = e.getAsJsonObject();
                sb.append("  ").append(m.get("attribute").getAsString()).append(" ").append(m.get("operation").getAsString()).append(" ")
                    .append(m.get("amount").getAsDouble()).append(" slot=").append(m.get("slot").getAsString()).append(" id=").append(m.get("id").getAsString()).append("\n");
            }
        }
        sb.append("\n## Components (values in the .json)\n");
        for (String k : o.getAsJsonObject("components").keySet()) sb.append("  ").append(k).append("\n");
        return sb.toString();
    }

    private static String element(JsonObject x) {
        return x.get("kind").getAsString().equals("text")
            ? String.format("  %2d text %s%n", x.get("index").getAsInt(), x.get("text").getAsString())
            : String.format("  %2d COMPONENT %s%n", x.get("index").getAsInt(), x.get("class").getAsString());
    }
}
