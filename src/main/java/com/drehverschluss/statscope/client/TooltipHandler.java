package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.cache.TooltipCache;
import com.drehverschluss.statscope.core.cache.TooltipSource;
import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareText;
import com.drehverschluss.statscope.core.view.DebugInfo;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.client.render.FontMeasure;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridLayout;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import net.minecraft.client.gui.Font;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.ClientTooltipFlag;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.AddAttributeTooltipsEvent;
import net.neoforged.neoforge.client.event.GatherSkippedAttributeTooltipsEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;
import org.jetbrains.annotations.Nullable;

/**
 * The tooltip events (concept 4.7).
 * <ol>
 * <li>{@link GatherSkippedAttributeTooltipsEvent} (LOWEST): for equipment, and only when GatherComponents is sure to
 *     follow (render thread, player set, {@link ClientTooltipFlag}), remember the skips of other mods and hide NeoForge's
 *     attribute lines. Apotheosis' gem skips are ignored on purpose (gems count to the total).</li>
 * <li>{@link AddAttributeTooltipsEvent} (LOWEST): put an invisible marker where the attribute lines were. It tells
 *     GatherComponents that the attributes were taken over for exactly this text, and Better Combat finds its
 *     "item.modifiers" anchor for "Two-Handed".</li>
 * <li>{@link RenderTooltipEvent.GatherComponents} (LOWEST): rebuild the content (index 0 stays), cached. A cached tooltip is
 *     only used when the item and the incoming elements are still the same ({@link TooltipSource}, concept 16.4).</li>
 * </ol>
 */
public final class TooltipHandler {
    /** Invisible marker line (translation is empty); key starts with "item.modifiers" for Better Combat. */
    public static final String MARKER_KEY = "item.modifiers.statscope";
    private static final long PLAYER_TTL_MS = 750;

    /**
     * Cached result: the model (for the dump) and the finished elements without index 0.
     *
     * @param layout shared layout of the drawn hybrid view, or null for the text view
     * @param compare  the comparison shown in it (phase 4), or null
     * @param partners the equipped items it was compared with, or null
     */
    public record Built(TooltipModel model, List<Either<FormattedText, TooltipComponent>> elements, @Nullable HybridLayout layout,
                        @Nullable CompareView compare, @Nullable ComparePartners.Result partners) {}

    /** A cache entry: the result and what it was built from (checked on every hit). */
    public record Cached(Built built, TooltipSource source) {}

    private static final TooltipCache<Cached> CACHE = new TooltipCache<>(64, System::currentTimeMillis);
    /**
     * Models of equipped items for the comparison (phase 4). Only the item is checked on a hit: the lines of an equipped item
     * exist only once it is built (that is what this cache saves), so these entries keep their 750 ms.
     */
    private static final TooltipCache<Cached> PARTNERS = new TooltipCache<>(32, System::currentTimeMillis);
    /** Set while an equipped item is built for a comparison: GatherComponents only builds and keeps it. */
    @Nullable
    private static ItemStack partnerBuilding;
    @Nullable
    private static Built partnerBuilt;
    static long partnerNanos, partnerCount;
    /** Hovered stack whose tooltip shows the comparison side by side, and its result (drawn by {@link SideBySide}). */
    @Nullable
    private static ItemStack sideStack;
    @Nullable
    private static Built sideBuilt;
    private static final Map<ItemStack, AttributeReader.Skips> PENDING = new IdentityHashMap<>();
    /** Tooltips whose drawn components failed, with what they were built from: they keep the text view until the next reload. */
    private static final Map<TooltipCache.Key, TooltipSource> FAILED = new HashMap<>();
    private static ItemStack insideAddAttributes;
    /** Set while a pinned tooltip of Tooltip Overhaul is built (phase 6.5): no comparison there. */
    private static boolean pinnedBuilding;
    /** Set by the dump command: Statscope stays out of the way. */
    static boolean bypass;
    /** Debug slot: last result per stack (dump) and the elements seen while bypassing. */
    @Nullable
    static Built lastBuilt;
    @Nullable
    static List<Either<FormattedText, TooltipComponent>> lastBypassElements;
    static long buildNanos, buildCount;

    private TooltipHandler() {}



    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, GatherSkippedAttributeTooltipsEvent.class, TooltipHandler::onGatherSkipped);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, AddAttributeTooltipsEvent.class, e -> insideAddAttributes = e.getStack());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, AddAttributeTooltipsEvent.class, TooltipHandler::onAddAttributes);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderTooltipEvent.GatherComponents.class, TooltipHandler::onGather);
    }

    /** Short note in the hint line of the tooltip after a key switched the style or the comparison mode (HALT 1, e). */
    @Nullable
    private static Component flash;
    private static long flashUntil;
    private static final long FLASH_MS = 2000;

    /** Shows the note for about two seconds in the hint line of every Statscope tooltip ("Style: Diablo"). */
    static void flash(Component note) {
        flash = note;
        flashUntil = System.currentTimeMillis() + FLASH_MS;
        invalidate();
    }

    public static void invalidate() {
        CACHE.invalidate();
        PARTNERS.invalidate();
        sideStack = null;
        sideBuilt = null;
        CompareSupport.invalidate();
        FAILED.clear();
        EquipmentDetector.invalidate();
        lastBuilt = null;
    }

    public static TooltipCache<Cached> cache() {
        return CACHE;
    }

    // ------------------------------------------------------------------------------------------------ 1. skips

    private static void onGatherSkipped(GatherSkippedAttributeTooltipsEvent e) {
        try {
            AttributeTooltipContext ctx = e.getContext();
            ItemStack stack = e.getStack();
            if (bypass || !StatscopeConfig.ENABLED.get() || e.isSkippingAll()) return;
            if (!Minecraft.getInstance().isSameThread() || ctx.player() == null || !(ctx.flag() instanceof ClientTooltipFlag)) return;
            // a second query for the same stack from inside AddAttributeTooltipsEvent (Curios asks for its ring lines): leave it alone
            if (insideAddAttributes == stack) return;
            EquipmentDetector.Equipment eq = EquipmentDetector.detect(stack);
            if (eq == null) return;
            Set<ResourceLocation> exempt = new HashSet<>();
            for (CompatProvider p : CompatManager.active()) p.exemptSkippedIds(stack, exempt::add);
            Set<ResourceLocation> ids = new HashSet<>();
            Set<EquipmentSlotGroup> groups = new HashSet<>();
            for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
                if (e.isSkipped(g)) {
                    groups.add(g);
                    continue;
                }
                stack.forEachModifier(g, (attr, mod) -> {
                    if (e.isSkipped(mod.id()) && !exempt.contains(mod.id())) ids.add(mod.id());
                });
            }
            if (PENDING.size() > 16) PENDING.clear();
            PENDING.put(stack, new AttributeReader.Skips(Set.copyOf(ids), Set.copyOf(groups)));
            if (eq.template().equals("jewelry")) {
                // jewelry: hide the groups one by one instead of skipAll, so Curios still writes its "When worn as ring:" lines
                for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) e.skipGroup(g);
            } else {
                e.setSkipAll(true);
            }
        } catch (Throwable t) {
            failOnce(t);
        }
    }

    private static void onAddAttributes(AddAttributeTooltipsEvent e) {
        insideAddAttributes = null;
        // the same conditions as the skip: the creative search builds its text on a worker thread without a player
        // and must neither see the marker nor touch PENDING (phase 6, check c)
        AttributeTooltipContext ctx = e.getContext();
        if (!Minecraft.getInstance().isSameThread() || ctx.player() == null || !(ctx.flag() instanceof ClientTooltipFlag)) return;
        if (!bypass && PENDING.containsKey(e.getStack()) && e.shouldShow()) {
            e.addTooltipLines(Component.translatable(MARKER_KEY));
        }
    }

    // ------------------------------------------------------------------------------------------------ 3. rebuild

    private static void onGather(RenderTooltipEvent.GatherComponents e) {
        List<Either<FormattedText, TooltipComponent>> list = e.getTooltipElements();
        if (bypass) {
            lastBypassElements = List.copyOf(list);
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            ItemStack stack = e.getItemStack();
            boolean nested = partnerBuilding != null;
            if (flash != null && System.currentTimeMillis() > flashUntil) {
                flash = null;
                CACHE.invalidate();
            }
            if (nested && stack != partnerBuilding) return; // another tooltip inside the partner build: leave it alone
            if (!StatscopeConfig.ENABLED.get() || player == null || stack.isEmpty() || list.size() < 2) return;
            EquipmentDetector.Equipment eq = EquipmentDetector.detect(stack);
            if (eq == null) return;
            boolean takenOver = containsMarker(list);
            AttributeReader.Skips skips = takenOver ? pendingSkips(stack) : null;
            boolean alt = StatscopeKeys.isDown(StatscopeKeys.ABILITIES), ctrl = StatscopeKeys.isDown(StatscopeKeys.INFO);
            boolean debug = !nested && StatscopeConfig.DEBUG_KEY.get() && StatscopeKeys.isDown(StatscopeKeys.DEBUG);
            // the equipped items drawn next to the hovered one (side by side) carry no key hint (phase 5, part 0)
            boolean side = SideBySide.isDrawing();
            boolean advanced = mc.options.advancedItemTooltips;
            StyleDef style = RulesLoader.style();
            // comparison with the equipped item (phase 4): only while the compare key is held, never for the partner itself
            CompareView.Mode mode = nested || pinnedBuilding ? CompareView.Mode.OFF : StatscopeConfig.compareMode();
            ComparePartners.Result partners = null;
            if (mode != CompareView.Mode.OFF && StatscopeKeys.isDown(StatscopeKeys.COMPARE)) {
                partners = ComparePartners.find(stack, eq, player);
                if (partners.self()) partners = null;
                CompareSupport.noteConflictsOnce();
            }
            int cmpState = partners == null ? 0 : 31 * (mode.ordinal() + 1) + partners.hash();
            TooltipCache.Key key = new TooltipCache.Key(ItemStack.hashItemAndComponents(stack), stack.getCount(),
                (alt ? 1 : 0) | (ctrl ? 2 : 0) | (debug ? 4 : 0) | (side ? 8 : 0) | (flash != null ? 16 : 0) | (pinnedBuilding ? 32 : 0),
                advanced, mc.options.languageCode, RulesLoader.styleId() + "@" + mc.getWindow().getGuiScale(), list.size(), takenOver, CACHE.generation(),
                cmpState);
            List<ItemStack> partnerStacks = partnerStacks(partners);
            Cached hit = CACHE.get(key, c -> c.source().matches(stack, list, partnerStacks));
            Built built = hit == null ? null : hit.built();
            if (built != null && built.layout() != null && built.layout().failed()) {
                // a component failed to draw: this tooltip falls back to the text view (until the next reload)
                if (FAILED.size() > 256) FAILED.clear();
                FAILED.put(key, hit.source());
                built = textView(built.model(), style, alt, ctrl, built.compare(), debug, side, !pinnedBuilding);
                CACHE.put(key, new Cached(built, hit.source()), built.model().playerDependent() || built.compare() != null ? PLAYER_TTL_MS : -1);
            }
            if (built == null) {
                long t0 = System.nanoTime();
                // what this tooltip is built from, taken before the build (the incoming text frozen as a copy)
                TooltipSource source = TooltipSource.of(stack, list, partnerStacks);
                TooltipSource failedBefore = FAILED.get(key);
                TooltipFlag flag = advanced ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL;
                TooltipModel model = TooltipBuilder.build(stack, eq, list, skips, player, flag, alt, ctrl, style);
                CompareView cv = partners != null ? compareView(model, partners, mode, stack) : null;
                built = null;
                if (style.hybrid() && !StatscopeConfig.SHOW_SECTION_LABELS.get() && (failedBefore == null || !failedBefore.matches(stack, list, partnerStacks))) {
                    try {
                        HybridView.Options opt = new HybridView.Options(alt, ctrl, !side ? hintLine(model, style, !pinnedBuilding) : null,
                            headerWidth(stack, list.get(0), mc.font), mc.getWindow().getGuiScale(), cv, debug ? DEBUG_INFO : null,
                            HeaderSupport.active(), headerInset(stack));
                        HybridView.Result r = HybridView.build(model, style, opt, new FontMeasure(mc.font));
                        built = new Built(model, List.copyOf(r.elements()), r.layout(), cv, partners);
                    } catch (Throwable t) {
                        hybridFailed(t);
                    }
                }
                if (built == null) built = textView(model, style, alt, ctrl, cv, debug, side, !pinnedBuilding);
                CACHE.put(key, new Cached(built, source), model.playerDependent() || cv != null ? PLAYER_TTL_MS : -1);
                buildNanos += System.nanoTime() - t0;
                buildCount++;
            }
            if (nested) {
                partnerBuilt = built; // only built, never drawn
                return;
            }
            List<Either<FormattedText, TooltipComponent>> elements = built.elements();
            // text view: lines made of parts break only at their separators (phase 6.5)
            if (built.layout() == null) elements = TextWrap.atSeparators(elements, list.get(0), e, mc);
            if (pinnedBuilding) {
                list.subList(1, list.size()).clear();
                list.addAll(elements);
                return;
            }
            if (built.compare() != null && built.compare().mode() == CompareView.Mode.SIDE_BY_SIDE && built.partners() != null) {
                sideStack = stack;
                sideBuilt = built;
            } else if (stack == sideStack) {
                sideStack = null;
                sideBuilt = null;
            }
            lastBuilt = built;
            Either<FormattedText, TooltipComponent> head = list.get(0);
            list.clear();
            list.add(head);
            list.addAll(elements);
        } catch (Throwable t) {
            failOnce(t);
        }
    }

    /** The equipped items of the comparison, empty without one (part of what a cached tooltip was built from). */
    private static List<ItemStack> partnerStacks(@Nullable ComparePartners.Result partners) {
        if (partners == null || partners.partners().isEmpty()) return List.of();
        List<ItemStack> out = new ArrayList<>(partners.partners().size());
        for (ComparePartners.Partner p : partners.partners()) out.add(p.stack());
        return out;
    }

    private static Built textView(TooltipModel model, StyleDef style, boolean alt, boolean ctrl, @Nullable CompareView cv, boolean debug, boolean side,
                                  boolean compareHint) {
        TextView.Options opt = new TextView.Options(alt, ctrl, StatscopeConfig.SHOW_SECTION_LABELS.get(),
            !side ? hintLine(model, style, compareHint) : null, cv, debug ? DEBUG_INFO : null);
        return new Built(model, List.copyOf(TextView.build(model, style, opt)), null, cv, null);
    }

    /** Rule data for the debug key (phase 5): the file of a line rule and its {@code replaced_by}. */
    static final DebugInfo DEBUG_INFO = new DebugInfo() {
        @Override
        public String fileOf(String ruleId) {
            return RulesLoader.rules().fileOf(ruleId);
        }

        @Override
        public String replacedBy(String ruleId) {
            var r = RulesLoader.rules().rule(ruleId);
            return r == null ? null : r.replacedBy().orElse(null);
        }
    };

    // ------------------------------------------------------------------------------------------------ comparison

    /**
     * The comparison of the hovered model with the main partner (and short notes for the other equipped rings). The
     * partner runs through the same build as a tooltip ({@link #partnerModel}).
     */
    private static CompareView compareView(TooltipModel model, ComparePartners.Result partners, CompareView.Mode mode, ItemStack hovered) {
        ComparePartners.Partner main = partners.main();
        if (main == null) return CompareView.nothing(mode);
        TooltipModel pm = partnerModel(main.stack());
        if (pm == null) return CompareView.nothing(mode);
        CompareResult r = Comparison.compare(model, pm, partners.replaces(), CompareSupport::polarity);
        List<Component> notes = new ArrayList<>();
        twoHandedNotes(hovered, main, notes);
        for (int i = 1; i < partners.partners().size(); i++) {
            ComparePartners.Partner o = partners.partners().get(i);
            TooltipModel om = partnerModel(o.stack());
            if (om == null) continue;
            CompareResult or = Comparison.compare(model, om, false, CompareSupport::polarity);
            StyleDef st = RulesLoader.style();
            notes.add(CompareText.also(partnerName(o.stack()), or, st.compare(), Style.EMPTY.withColor(st.hybrid() ? st.hybridColors().status() : st.colors().dim())));
        }
        return new CompareView(mode, r, partnerName(main.stack()), partners.replaces(), List.copyOf(notes));
    }

    /**
     * Better Combat empties the off hand while a two-handed weapon is held (its {@code getItemBySlot} mixin): a note when the
     * swap stops or frees the off hand item, or when the compared off hand item is blocked (HALT 1, 3.4).
     */
    private static void twoHandedNotes(ItemStack hovered, ComparePartners.Partner main, List<Component> notes) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return;
        ItemStack off = player.getInventory().offhand.get(0);
        if (off.isEmpty()) return;
        StyleDef.Compare c = RulesLoader.style().compare();
        if ("mainhand".equals(main.slot())) {
            boolean h = twoHanded(hovered), e = twoHanded(main.stack());
            if (h && !e) notes.add(Component.translatable("statscope.compare.twohanded.blocks", partnerName(off)).withStyle(Style.EMPTY.withColor(c.worse())));
            else if (!h && e) notes.add(Component.translatable("statscope.compare.twohanded.frees", partnerName(off)).withStyle(Style.EMPTY.withColor(c.better())));
        } else if ("offhand".equals(main.slot()) && twoHanded(player.getInventory().getSelected())) {
            notes.add(Component.translatable("statscope.compare.twohanded.blocked").withStyle(Style.EMPTY.withColor(c.worse())));
        }
    }

    private static boolean twoHanded(ItemStack s) {
        for (CompatProvider p : CompatManager.active()) {
            CompatProvider.WeaponRange w = p.weaponRange(s);
            if (w != null) return w.twoHanded();
        }
        return false;
    }

    /** The side-by-side result of the hovered stack drawn this frame, or null. */
    @Nullable
    static Built sideBySideFor(ItemStack stack) {
        return stack == sideStack ? sideBuilt : null;
    }

    /** Name of an equipped item in its color, as the tooltip title shows it. */
    static Component partnerName(ItemStack s) {
        return Component.empty().append(s.getHoverName()).withStyle(s.getRarity().getStyleModifier());
    }

    /**
     * Model of an equipped item: its tooltip lines and {@code GatherComponents} like a real tooltip (so every
     * integration and line rule takes part), built but not drawn; kept in its own cache.
     */
    @Nullable
    static TooltipModel partnerModel(ItemStack p) {
        Built b = partnerBuilt(p);
        return b == null ? null : b.model();
    }

    @Nullable
    static Built partnerBuilt(ItemStack p) {
        Minecraft mc = Minecraft.getInstance();
        boolean alt = StatscopeKeys.isDown(StatscopeKeys.ABILITIES), ctrl = StatscopeKeys.isDown(StatscopeKeys.INFO);
        TooltipCache.Key k = new TooltipCache.Key(ItemStack.hashItemAndComponents(p), p.getCount(), (alt ? 1 : 0) | (ctrl ? 2 : 0),
            mc.options.advancedItemTooltips, mc.options.languageCode, RulesLoader.styleId() + "@" + mc.getWindow().getGuiScale(), 0, true,
            PARTNERS.generation(), 1);
        Cached c = PARTNERS.get(k, e -> e.source().sameItem(p));
        if (c != null) return c.built();
        long t0 = System.nanoTime();
        List<Component> lines = net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, p);
        partnerBuilding = p;
        partnerBuilt = null;
        try {
            ClientHooks.gatherTooltipComponents(p, lines, p.getTooltipImage(), 0, mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight(), mc.font);
        } finally {
            partnerBuilding = null;
        }
        Built b = partnerBuilt;
        partnerBuilt = null;
        if (b == null) return null;
        PARTNERS.put(k, new Cached(b, TooltipSource.of(p, null, List.of())), PLAYER_TTL_MS);
        partnerNanos += System.nanoTime() - t0;
        partnerCount++;
        return b;
    }

    /**
     * Content of a pinned tooltip of Tooltip Overhaul for equipment (phase 6.5): the tooltip lines with the client flag
     * and {@code GatherComponents}, like a hovered tooltip but without a comparison; null for other items (Tooltip
     * Overhaul builds them itself).
     */
    @Nullable
    public static List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> pinnedComponents(ItemStack stack, Font font, int width) {
        Minecraft mc = Minecraft.getInstance();
        if (bypass || !StatscopeConfig.ENABLED.get() || mc.player == null || stack.isEmpty() || !mc.isSameThread()) return null;
        if (EquipmentDetector.detect(stack) == null) return null;
        List<Component> lines = net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, stack);
        pinnedBuilding = true;
        try {
            return ClientHooks.gatherTooltipComponents(stack, lines, stack.getTooltipImage(), 0, width, mc.getWindow().getGuiScaledHeight(), font);
        } finally {
            pinnedBuilding = false;
        }
    }

    /** Indent of the title line (Tooltip Overhaul's icon), 0 without Tooltip Overhaul. */
    private static int headerInset(ItemStack stack) {
        int inset = 0;
        for (CompatProvider p : CompatManager.active()) inset = Math.max(inset, p.headerInset(stack));
        return inset;
    }

    /**
     * Width of the title line as the tooltip renderer lays it out: the title plus Tooltip Overhaul's indent (icon), and
     * the rating line under it; without Tooltip Overhaul just the title (vanilla).
     */
    private static int headerWidth(ItemStack stack, Either<FormattedText, TooltipComponent> head, Font font) {
        int title = head.left().map(font::width).orElse(0);
        int inset = 0;
        Component extra = null;
        for (CompatProvider p : CompatManager.active()) {
            int i = p.headerInset(stack);
            if (i >= 0) {
                inset = Math.max(inset, i);
                if (extra == null) extra = p.headerExtra(stack);
            }
        }
        int w = title + inset;
        if (extra != null) w = Math.max(w, font.width(extra) + inset);
        return w;
    }

    private static final Set<String> HYBRID_LOGGED = new HashSet<>();

    private static void hybridFailed(Throwable t) {
        if (HYBRID_LOGGED.add(t.toString())) {
            Statscope.LOGGER.error("Statscope: building the hybrid view failed, this tooltip uses the text view: {}", t.toString());
            Statscope.LOGGER.debug("Statscope: stack trace of the failed hybrid view", t);
        }
    }

    private static boolean containsMarker(List<Either<FormattedText, TooltipComponent>> list) {
        for (Either<FormattedText, TooltipComponent> el : list) {
            if (el.left().isPresent() && el.left().get() instanceof Component c && c.getContents() instanceof TranslatableContents tc
                && tc.getKey().equals(MARKER_KEY)) return true;
        }
        return false;
    }

    private static AttributeReader.Skips pendingSkips(ItemStack stack) {
        AttributeReader.Skips s = PENDING.get(stack);
        if (s != null) return s;
        for (Map.Entry<ItemStack, AttributeReader.Skips> en : PENDING.entrySet()) {
            if (ItemStack.isSameItemSameComponents(en.getKey(), stack)) return en.getValue();
        }
        return AttributeReader.Skips.NONE;
    }

    /**
     * The hint line: the note of a key switch ({@link #flash}) in front of the key hint (if that is on).
     *
     * @param compareHint "[Shift] Compare" may show (not in pinned tooltips, they have no comparison; phase 6.5)
     */
    @Nullable
    private static Component hintLine(TooltipModel model, StyleDef style, boolean compareHint) {
        Component hint = StatscopeConfig.KEY_HINT.get() ? keyHint(model, style, compareHint) : null;
        if (flash == null) return hint;
        var c = Component.empty().append(Component.empty().append(flash).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())));
        if (hint != null) c.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(style.hybridColors().status()))).append(hint);
        return c;
    }

    @Nullable
    private static Component keyHint(TooltipModel model, StyleDef style, boolean compareHint) {
        List<Component> parts = new ArrayList<>(2);
        if (model.hasContent(com.drehverschluss.statscope.core.model.Visibility.ALT)) {
            parts.add(Component.translatable("statscope.hint.abilities", keyName(StatscopeKeys.ABILITIES, style)));
        }
        if (model.hasContent(com.drehverschluss.statscope.core.model.Visibility.CTRL)) {
            parts.add(Component.translatable("statscope.hint.info", keyName(StatscopeKeys.INFO, style)));
        }
        // comparison (phase 4): only where a partner rule exists and the mode is not off
        if (compareHint && StatscopeConfig.compareMode() != CompareView.Mode.OFF && RulesLoader.rules().compare().partner(model.template()) != null
            && !StatscopeKeys.COMPARE.isUnbound()) {
            parts.add(Component.translatable("statscope.hint.compare", keyName(StatscopeKeys.COMPARE, style)));
        }
        if (parts.isEmpty()) return null;
        var c = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) c.append(" · ");
            c.append(parts.get(i));
        }
        return c.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(style.hybrid() ? style.hybridColors().status() : style.colors().hint()));
    }

    private static Component keyName(net.minecraft.client.KeyMapping mapping, StyleDef style) {
        return style.hybrid() && style.footer().shortKeyNames() ? StatscopeKeys.shortName(mapping) : StatscopeKeys.name(mapping);
    }



    private static boolean failed;

    private static void failOnce(Throwable t) {
        if (failed) return;
        failed = true;
        Statscope.LOGGER.error("Statscope: tooltip rebuild failed, the tooltip stays as it is: {}", t.toString(), t);
    }
}
