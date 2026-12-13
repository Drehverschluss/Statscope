package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.compare.Numbers;
import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.enchant.EnchantAnalyzer;
import com.drehverschluss.statscope.core.enchant.EnchantAnalyzer.Effect;
import com.drehverschluss.statscope.core.enchant.EnchantNames;
import com.drehverschluss.statscope.core.enchant.EnchantRules.Category;
import com.drehverschluss.statscope.core.enchant.LevelValues;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Enchantments from the client's registry (concept 14.1, phase 3.5): the level the game uses (NeoForge
 * {@code getAllEnchantments}, including levels of Apotheosis gems and affixes), the effects of the definition evaluated
 * for that level (pack overrides and enchantments of other mods count automatically), the condition texts of the rule
 * files, and the shares for the attribute section: damage per hit without a target condition (Sharpness) as part of
 * Attack Damage, attribute effects recognized by their modifier id. Without a registry (no world) nothing is built and
 * the original lines stay.
 */
public final class EnchantmentReader {
    /** Data source: vanilla enchantment lines and Enchantment Descriptions' lines are replaced. */
    public static final String SOURCE = "statscope:enchantments";
    private static final ResourceLocation ATTACK_DAMAGE = ResourceLocation.withDefaultNamespace("generic.attack_damage");
    private static final Map<Enchantment, List<Effect>> CACHE = new WeakHashMap<>();
    private static RuleSet cachedFor;

    private EnchantmentReader() {}

    /** Damage per hit an enchantment adds to an attribute line ("+3" for Sharpness V on Attack Damage). */
    public record Share(ResourceLocation attribute, double amount, Component label) {}

    /** Attribute modifiers of an enchantment: ids starting with {@code prefix} belong to it. */
    public record ModifierOwner(String prefix, Component label) {}

    /** What the attribute reader needs. */
    public record Result(List<Share> shares, List<ModifierOwner> owners) {
        public static final Result NONE = new Result(List.of(), List.of());
    }

    public static synchronized void invalidate() {
        CACHE.clear();
    }

    public static Result read(ItemStack stack, List<CompatProvider> providers, DataContext ctx, DataOutput out) {
        ItemEnchantments base = stack.getEnchantments();
        if (base.isEmpty() && providers.isEmpty()) return Result.NONE;
        RegistryAccess access = ctx.player().level().registryAccess();
        HolderLookup.RegistryLookup<Enchantment> lookup = access.lookup(Registries.ENCHANTMENT).orElse(null);
        if (lookup == null) return Result.NONE;
        ItemEnchantments all = stack.getAllEnchantments(lookup);
        if (all.isEmpty()) return Result.NONE;

        // where added levels come from (Apotheosis gems and affixes)
        Map<Holder<Enchantment>, List<Component>> origins = new LinkedHashMap<>();
        Map<Holder<Enchantment>, Integer> explained = new LinkedHashMap<>();
        for (CompatProvider p : providers) {
            p.enchantmentLevels(stack, lookup, (ench, added, source) -> {
                origins.computeIfAbsent(ench, k -> new ArrayList<>()).add(Component.translatable("statscope.enchantment.origin.part",
                    (added > 0 ? "+" : "") + added, source.getString()));
                explained.merge(ench, added, Integer::sum);
            });
        }

        List<Share> shares = new ArrayList<>();
        List<ModifierOwner> owners = new ArrayList<>();
        ModifierAmounts amounts = ModifierAmounts.of(stack, providers, ctx.player()); // effective values of attribute effects (Afterwear's wear)
        boolean show = base.isEmpty() || base.equals(base.withTooltip(true)); // showInTooltip is not public
        for (Holder<Enchantment> h : ordered(all, lookup)) {
            int level = all.getLevel(h);
            int baseLevel = base.getLevel(h);
            boolean raised = level != baseLevel;
            Component full = Enchantment.getFullname(h, level);
            // phase 11 (concept 16.3): the icon comes only from the enchantment's own name, never from a level glyph
            Component name = h.value().description();
            Component plainName = Component.literal(EnchantNames.plainName(name, full)); // keeps the level (glyph)
            List<Effect> effects = effects(h, access, ctx.rules());
            List<Component> numbers = new ArrayList<>();
            List<Component> wear = new ArrayList<>();
            boolean flatDamage = false, protection = false;
            for (Effect e : effects) {
                if (!applies(e, stack)) continue;
                switch (e.category()) {
                    case DAMAGE -> {
                        Component n = damage(e, level, shares, plainName);
                        if (n != null) numbers.add(n);
                        if (n != null && isFlatShare(e)) flatDamage = true;
                    }
                    case ATTRIBUTE -> {
                        Component n = attribute(e, level, amounts, wear);
                        if (n != null) numbers.add(n);
                        if (e.modifierId() != null) owners.add(new ModifierOwner(e.modifierId() + "/", plainName));
                    }
                    case PROTECTION -> {
                        Component n = protection(e, level, effects, stack);
                        if (n != null) {
                            numbers.add(n);
                            protection = true;
                        }
                    }
                    case OTHER -> {
                        Component n = other(e, level);
                        if (n != null) numbers.add(n);
                    }
                    default -> {
                    }
                }
            }
            if (!show) continue;
            Texts.IconSplit sp = EnchantNames.split(name, full);
            TextColor valueColor = raised ? ctx.style().colors().improved() : ctx.style().hybridColors().enchantmentValue();
            MutableComponent value = null;
            for (Component n : distinct(numbers)) {
                if (value == null) value = Component.empty();
                else value.append(" · ");
                value.append(n);
            }
            if (value != null) value = Component.empty().append(value).withStyle(Style.EMPTY.withColor(valueColor));
            // 0.1.1 (concept 15.8): the line shows name and level as in the game; the numbers only with the info key, and
            // then the comparison compares them instead of the level
            if (!ctx.ctrl()) value = null;
            MutableComponent line = Component.empty().append(full);
            if (value != null) line.append("  ").append(value);
            out.add(TooltipLine.data(line, SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
                .withPayload(new Payload.Enchant(sp.icon(), sp.rest(), value))
                .withIdent(TooltipLine.Ident.of((h.is(EnchantmentTags.CURSE) ? "curse:" : "ench:")
                    + h.unwrapKey().map(k -> k.location().toString()).orElse("?"), plainName, level)));
            // info key: origin of the level, description, notes
            if (raised) {
                MutableComponent o = Component.empty();
                o.append(baseLevel > 0 ? Component.translatable("enchantment.level." + baseLevel) : Component.literal("0"));
                for (Component part : origins.getOrDefault(h, List.of())) o.append(" ").append(part);
                int rest = level - baseLevel - explained.getOrDefault(h, 0);
                if (rest != 0) o.append(" ").append(Component.translatable("statscope.enchantment.origin.other", (rest > 0 ? "+" : "") + rest));
                info(out, Component.translatable("statscope.enchantment.origin", o), "data:enchantment_origin");
            }
            for (Component w : wear) info(out, w, "data:enchantment_wear");
            Component desc = description(h);
            if (desc != null) info(out, desc, "data:enchantment_description");
            if (flatDamage && ModList.get() != null && ModList.get().isLoaded("bettercombat")) {
                info(out, Component.translatable("statscope.enchantment.note.combo"), "data:enchantment_note");
            }
            if (protection) info(out, protectionNote(), "data:enchantment_note");
        }
        if (show) out.activate(SOURCE);
        return new Result(List.copyOf(shares), List.copyOf(owners));
    }

    private static void info(DataOutput out, Component text, String rule) {
        out.add(TooltipLine.data(Component.literal("   ").append(text).withStyle(Style.EMPTY.withColor(0xA0A0A0)), SectionId.ENCHANTMENTS, "statscope", rule,
            Visibility.CTRL).withPayload(new Payload.Paragraph("enchantment_info", text, false, null)));
    }

    /** Vanilla order: the tag {@code minecraft:tooltip_order} first, then the rest in the order of the item. */
    private static List<Holder<Enchantment>> ordered(ItemEnchantments all, HolderLookup.RegistryLookup<Enchantment> lookup) {
        List<Holder<Enchantment>> out = new ArrayList<>();
        HolderSet<Enchantment> order = lookup.get(EnchantmentTags.TOOLTIP_ORDER).map(s -> (HolderSet<Enchantment>) s).orElse(HolderSet.direct());
        for (Holder<Enchantment> h : order) if (all.getLevel(h) > 0) out.add(h);
        for (Holder<Enchantment> h : all.keySet()) if (!out.contains(h)) out.add(h);
        return out;
    }

    /** Effects of an enchantment (cached per definition; the definitions are replaced when the world changes). */
    private static synchronized List<Effect> effects(Holder<Enchantment> h, RegistryAccess access, RuleSet rules) {
        if (cachedFor != rules) {
            CACHE.clear();
            cachedFor = rules;
        }
        Enchantment e = h.value();
        List<Effect> cached = CACHE.get(e);
        if (cached != null) return cached;
        JsonObject effects = null;
        JsonElement json = Enchantment.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), e).result().orElse(null);
        if (json != null && json.isJsonObject() && json.getAsJsonObject().get("effects") instanceof JsonObject o) effects = o;
        String id = h.unwrapKey().map(k -> k.location().toString()).orElse("?");
        List<Effect> list = List.copyOf(EnchantAnalyzer.analyze(id, effects, rules.enchantments()));
        CACHE.put(e, list);
        return list;
    }

    /** Conditions that only test the item ({@code match_tool}) are evaluated here. */
    private static boolean applies(Effect e, ItemStack stack) {
        for (EnchantAnalyzer.ItemCheck c : e.cond().itemChecks()) {
            if (matches(c.items(), stack) == c.inverted()) return false;
        }
        return true;
    }

    private static boolean matches(JsonElement items, ItemStack stack) {
        if (items.isJsonArray()) {
            for (JsonElement el : items.getAsJsonArray()) if (matches(el, stack)) return true;
            return false;
        }
        if (!items.isJsonPrimitive()) return false;
        String s = items.getAsString();
        if (s.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(s.substring(1));
            return tag != null && stack.is(TagKey.create(Registries.ITEM, tag));
        }
        ResourceLocation id = ResourceLocation.tryParse(s);
        return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
    }

    // ------------------------------------------------------------------------------------------------ numbers

    private static boolean isFlatShare(Effect e) {
        return e.type().equals("add") && e.cond().countable() && e.cond().chance() == null && !"arrow_base".equals(e.cond().damageKind());
    }

    @Nullable
    private static Component damage(Effect e, int level, List<Share> shares, Component label) {
        Float v = LevelValues.eval(e.value(), level);
        if (v == null) return null;
        Component cond = condition(e);
        Component n;
        switch (e.type()) {
            case "add" -> {
                if ("arrow_base".equals(e.cond().damageKind())) {
                    n = Component.translatable("statscope.enchantment.arrow_damage", signed(v));
                } else if (cond != null) {
                    n = Component.translatable("statscope.enchantment.damage_against", signed(v), cond);
                } else {
                    n = Component.translatable("statscope.enchantment.damage", signed(v));
                    if (isFlatShare(e)) shares.add(new Share(ATTACK_DAMAGE, v, label));
                }
            }
            case "multiply" -> {
                String pct = Numbers.signedPercent((v - 1F) * 100F);
                n = cond != null ? Component.translatable("statscope.enchantment.damage_percent_against", pct, cond)
                    : Component.translatable("statscope.enchantment.damage_percent", pct);
            }
            default -> {
                return null;
            }
        }
        return withChance(e, level, n);
    }

    /**
     * "+40% Attack Damage" for an attribute effect. If the item is worn (Afterwear scales the modifiers of enchantments too)
     * the effective value, and "nominal +40% · wear ×0.98" into {@code wear} for the info key (0.1.1).
     */
    @Nullable
    private static Component attribute(Effect e, int level, ModifierAmounts amounts, List<Component> wear) {
        Float v = LevelValues.eval(e.value(), level);
        if (v == null || e.attribute() == null || e.operation() == null) return null;
        Holder<Attribute> attr = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.tryParse(e.attribute())).orElse(null);
        AttributeModifier.Operation op = switch (e.operation()) {
            case "add_value" -> AttributeModifier.Operation.ADD_VALUE;
            case "add_multiplied_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "add_multiplied_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> null;
        };
        if (attr == null || op == null) return null;
        double shown = v;
        if (e.modifierId() != null) {
            for (ModifierAmounts.Entry m : amounts.matching(e.modifierId() + "/")) {
                if (!m.attribute().equals(attr) || v == 0) continue;
                shown = m.effective().amount();
                double f = shown / v;
                if (Math.abs(f - 1) > 5e-4) {
                    wear.add(ModifierAmounts.wear(Component.literal(ModifierAmounts.signed(attr.value(), op, v, net.minecraft.world.item.TooltipFlag.NORMAL)), f));
                }
                break;
            }
        }
        Component c = attr.value().toComponent(new AttributeModifier(ResourceLocation.withDefaultNamespace("statscope_enchantment"), shown, op),
            net.minecraft.world.item.TooltipFlag.NORMAL);
        Component cond = condition(e);
        Component n = Component.literal(plain(c.getString()));
        if (cond != null) n = Component.translatable("statscope.enchantment.when", n, cond);
        return n;
    }

    /** "4 protection (−10%)": points of this enchantment alone; the share of damage like the game computes it. */
    @Nullable
    private static Component protection(Effect e, int level, List<Effect> all, ItemStack stack) {
        if (!e.type().equals("add")) return null;
        Float v = LevelValues.eval(e.value(), level);
        if (v == null) return null;
        String pct = Numbers.percent(reduction(v) * 100F);
        Component cond = condition(e);
        if (cond == null && !e.cond().countable()) return null;
        return cond != null ? Component.translatable("statscope.enchantment.protection_against", fmt(v), pct, cond)
            : Component.translatable("statscope.enchantment.protection", fmt(v), pct);
    }

    /** Share of damage the given protection points take away (Apothic Attributes replaces the formula, its config counts). */
    static float reduction(float points) {
        return 1F - CombatRules.getDamageAfterMagicAbsorb(1F, points);
    }

    private static Component protectionNote() {
        float max = reduction(10000F);
        int cap = 1;
        while (cap < 1000 && reduction(cap) < max - 1e-6F) cap++;
        return Component.translatable("statscope.enchantment.note.protection", Numbers.percent(reduction(1F) * 100F), Numbers.percent(max * 100F), cap);
    }

    @Nullable
    private static Component other(Effect e, int level) {
        Float v = LevelValues.eval(e.value(), level);
        String comp = e.component().substring(e.component().indexOf(':') + 1);
        Component n = null;
        switch (comp) {
            case "item_damage" -> {
                if (e.type().equals("remove_binomial") && v != null) n = Component.translatable("statscope.enchantment.unbreaking", Numbers.percent(v * 100F));
            }
            case "knockback" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.knockback", signed(v));
            }
            case "post_attack" -> {
                if (e.type().equals("ignite") && v != null) n = Component.translatable("statscope.enchantment.ignite", fmt(v));
                else if (e.type().equals("damage_entity") && "attacker".equals(e.affected())) {
                    Float max = LevelValues.eval(e.value2(), level);
                    if (v != null && max != null) n = Component.translatable("statscope.enchantment.thorns", fmt(v), fmt(max));
                }
            }
            case "projectile_spawned" -> {
                if (e.type().equals("ignite") && v != null) n = Component.translatable("statscope.enchantment.ignite", fmt(v));
            }
            case "armor_effectiveness" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.breach", Numbers.percent(-v * 100F));
            }
            case "smash_damage_per_fallen_block" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.density", signed(v));
            }
            case "repair_with_xp" -> {
                if (e.type().equals("multiply") && v != null) n = Component.translatable("statscope.enchantment.mending", fmt(v));
            }
            case "projectile_piercing" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.piercing", fmt(v));
            }
            case "projectile_count" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.projectiles", signed(v));
            }
            case "crossbow_charge_time" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.charge_time", signed(v));
            }
            case "trident_return_acceleration" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.loyalty", signed(v));
            }
            case "trident_spin_attack_strength" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.riptide", fmt(v));
            }
            case "fishing_time_reduction" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.lure", fmt(v));
            }
            case "fishing_luck_bonus" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.luck", signed(v));
            }
            case "equipment_drops" -> {
                if (e.type().equals("add") && v != null) n = Component.translatable("statscope.enchantment.equipment_drops", Numbers.signedPercent(v * 100F));
            }
            default -> {
            }
        }
        if (n == null) return null;
        Component cond = condition(e);
        if (cond != null) n = Component.translatable("statscope.enchantment.when", n, cond);
        return withChance(e, level, n);
    }

    private static Component withChance(Effect e, int level, Component n) {
        if (e.cond().chance() == null) return n;
        Float c = LevelValues.eval(e.cond().chance(), level);
        if (c == null || c >= 1F) return n;
        return Component.translatable("statscope.enchantment.chance", Numbers.percent(Math.max(0F, c) * 100F), n);
    }

    /** Text of a target/surroundings condition ("undead"), "conditional" for unknown ones, null if the number counts. */
    @Nullable
    private static Component condition(Effect e) {
        if (e.cond().countable()) return null;
        if (e.cond().texts().size() == 1 && !e.cond().unknown()) return Component.translatable(e.cond().texts().get(0));
        return Component.translatable("statscope.enchantment.condition.other");
    }

    @Nullable
    private static Component description(Holder<Enchantment> h) {
        // first the key of the name (Dungeons and Taverns: "enchantment.dnt.illagers_bane.desc" for nova_structures:illagers_bane),
        // then the key from the id (Enchantment Descriptions' convention)
        List<String> bases = new ArrayList<>();
        if (h.value().description().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) bases.add(tc.getKey());
        h.unwrapKey().ifPresent(k -> bases.add("enchantment." + k.location().getNamespace() + "." + k.location().getPath()));
        Language lang = Language.getInstance();
        for (String base : bases) {
            for (String suffix : new String[] {".desc", ".description", ".info"}) {
                if (lang.has(base + suffix)) return Component.translatable(base + suffix);
            }
        }
        return null;
    }

    private static List<Component> distinct(List<Component> in) {
        List<Component> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (Component c : in) {
            String s = c.getString();
            if (!seen.contains(s)) {
                seen.add(s);
                out.add(c);
            }
        }
        return out;
    }

    /** Text without formatting codes and icon glyphs ("Sharpness V"). */
    static String plain(String s) {
        int icon;
        while ((icon = Glyphs.firstIcon(s)) >= 0) s = Glyphs.strip(s, icon);
        return s.replaceAll("§.", "").replaceAll("\\s+", " ").strip();
    }

    static String fmt(double v) {
        return ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(v);
    }

    static String signed(double v) {
        return (v >= 0 ? "+" : "-") + fmt(Math.abs(v));
    }
}
