package com.drehverschluss.statscope.compat.spellengine;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.spell_engine.api.item.set.EquipmentSet;
import net.spell_engine.api.item.set.EquipmentSetRegistry;
import net.spell_engine.api.item.set.EquipmentSetTooltip;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellContainer;
import net.spell_engine.api.spell.container.SpellContainerHelper;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.client.gui.SpellTooltip;

/**
 * Spell Engine: spells and passives from {@code spell_engine:spell_container} and the equipment set from
 * {@code spell_engine:equipment_set}.
 * <ul>
 * <li>Spells: one line per spell ("Spell: Flurry", "Passive: …"); with Statscope's abilities key the details of
 *     {@link SpellTooltip#spellEntry} below it (they depend on the player: spell power, haste). Spell Engine's own spell
 *     lines are dropped ({@code replaced_by: spell_engine:spells}).</li>
 * <li>Set: name with worn pieces ("Astral Regalia ◆ ◆ ◇ ◇ 2/4"), one line per bonus (active or not, the bonus text of
 *     {@link EquipmentSetTooltip#bonusText} without its "(2) Set:" title), the pieces only with the info key. Worn pieces
 *     come from the player's active sets like in Spell Engine. The set text lines are dropped
 *     ({@code replaced_by: spell_engine:set}).</li>
 * </ul>
 * Both depend on the player, so the cache keeps them only briefly.
 */
public final class SpellEngineCompat implements CompatProvider {
    public static final String SOURCE = "spell_engine:spells";
    public static final String SET = "spell_engine:set";

    @Override
    public String id() {
        return "spell_engine";
    }

    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        if (stack.has(SpellDataComponents.EQUIPMENT_SET)) {
            out.playerDependent();
            set(stack, ctx, out);
        }
        spells(stack, ctx, out);
    }

    private static void spells(ItemStack stack, DataContext ctx, DataOutput out) {
        SpellContainer container = SpellContainerHelper.containerFromItemStack(stack);
        if (container == null || !container.isValid() || container.spell_ids().isEmpty()) return;
        Player player = ctx.player();
        var registry = SpellRegistry.from(player.level());
        List<Holder<Spell>> spells = new ArrayList<>();
        for (String id : container.spell_ids()) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) continue;
            registry.getHolder(rl).ifPresent(spells::add);
        }
        if (spells.isEmpty()) return;
        spells.sort(Comparator.comparingInt(h -> h.value().type.ordinal()));
        out.activate(SOURCE);
        out.playerDependent();
        StyleDef style = ctx.style();
        for (Holder<Spell> h : spells) {
            ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElseThrow();
            String kind = h.value().type.name().toLowerCase(Locale.ROOT);
            Component name = Component.translatable(SpellTooltip.spellTranslationKey(id));
            String labelKey = style.spells().labelKey() + "." + kind;
            if (!net.minecraft.locale.Language.getInstance().has(labelKey)) labelKey = "statscope.spell." + kind;
            Component line = Component.translatable(labelKey, name).withStyle(Style.EMPTY.withColor(style.hybridColors().spell()));
            out.add(TooltipLine.data(line, SectionId.SPELLS, "spell_engine", "data:spells", Visibility.ALWAYS)
                .withPayload(new Payload.Spell(kind, name, style.hybridColors().spell())).withIdent(TooltipLine.Ident.of("spell:" + id, name)));
            List<Component> details = SpellTooltip.spellEntry(h, player, stack, true, 0);
            String plainName = name.getString().strip();
            for (int i = 0; i < details.size(); i++) {
                Component d = details.get(i);
                if (i == 0 && d.getString().strip().equals(plainName)) continue; // the name, already shown
                out.add(TooltipLine.data(d, SectionId.SPELLS, "spell_engine", "data:spell_details", Visibility.ALT));
            }
        }
    }

    private static void set(ItemStack stack, DataContext ctx, DataOutput out) {
        ResourceLocation setId = stack.get(SpellDataComponents.EQUIPMENT_SET);
        Player player = ctx.player();
        if (setId == null || player == null) return;
        Optional<Holder.Reference<EquipmentSet.Definition>> entry = EquipmentSetRegistry.from(player.level()).getHolder(setId);
        if (entry.isEmpty()) return;
        EquipmentSet.Definition def = entry.get().value();
        List<ItemStack> worn = List.of();
        for (EquipmentSet.Result r : ((EquipmentSet.Owner) player).getActiveEquipmentSets()) {
            if (r.set().unwrapKey().equals(entry.get().unwrapKey())) worn = r.items();
        }
        int total = def.items().size();
        StyleDef style = ctx.style();
        Component name = Component.translatable(EquipmentSet.translationKey(entry.get()))
            .withStyle(Style.EMPTY.withColor(style.hybridColors().setName()));
        out.add(TooltipLine.data(name.copy().append(Component.literal(" (" + worn.size() + "/" + total + ")")), SectionId.SET_BONUS, "spell_engine",
            "data:set", Visibility.ALWAYS).withPayload(new Payload.SetBonus(name, worn.size(), total))
            .withIdent(TooltipLine.Ident.of("set:" + setId, name, worn.size())));
        for (EquipmentSet.Bonus bonus : def.bonuses()) {
            boolean active = worn.size() >= bonus.requiredPieceCount();
            for (Component body : bonusLines(EquipmentSetTooltip.bonusText(player, stack, bonus, active))) {
                MutableComponent text = Component.literal("(" + bonus.requiredPieceCount() + ") ").append(body)
                    .withStyle(Style.EMPTY.withColor(active ? style.hybridColors().setActive() : style.hybridColors().setInactive()));
                out.add(TooltipLine.data(text, SectionId.SET_BONUS, "spell_engine", "data:set_bonus", Visibility.ALWAYS).withOrder(10)
                    .withPayload(new Payload.Paragraph(active ? "set_active" : "set_inactive", text, false, null))
                    .withIdent(TooltipLine.Ident.of("set_bonus:" + setId + "#" + bonus.requiredPieceCount(), name, bonus.requiredPieceCount())));
            }
        }
        for (Holder<Item> item : def.items()) {
            boolean isWorn = worn.stream().anyMatch(w -> w.is(item.value()));
            Component piece = Component.translatable(item.value().getDescriptionId())
                .withStyle(Style.EMPTY.withColor(isWorn ? style.colors().text() : style.hybridColors().setInactive()));
            out.add(TooltipLine.data(piece, SectionId.SET_BONUS, "spell_engine", "data:set_piece", Visibility.CTRL).withOrder(20)
                .withPayload(new Payload.Paragraph(isWorn ? "set_piece_worn" : "set_piece", piece, false, null)));
        }
        out.activate(SET);
    }

    /**
     * The bonus text without Spell Engine's "(2) Set: " title: a single bonus line is appended to the title, several
     * follow it indented by one space.
     */
    private static List<Component> bonusLines(List<Component> lines) {
        List<Component> out = new ArrayList<>();
        if (lines.isEmpty()) return out;
        Component first = lines.get(0);
        if (first.getContents() instanceof TranslatableContents tc && tc.getKey().equals("equipment_set.logic.bonus.count")) {
            if (!first.getSiblings().isEmpty()) out.add(Component.empty().append(first.getSiblings().get(0)));
        } else {
            out.add(first);
        }
        for (int i = 1; i < lines.size(); i++) {
            Component l = lines.get(i);
            out.add(l.getSiblings().isEmpty() ? l : Component.empty().append(l.getSiblings().get(0)));
        }
        return out;
    }
}
