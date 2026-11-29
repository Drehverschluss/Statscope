package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/**
 * Loads rule and style files (concept 7): built in and from resource packs as client resources
 * ({@code assets/<ns>/statscope/rules/*.json}, {@code assets/<ns>/statscope/styles/<id>.json}), then the pack's own files
 * from {@code config/statscope/rules/} and {@code config/statscope/styles/}, which lie on top. Reloaded with F3+T and
 * {@code /statscope reload}.
 */
public final class RulesLoader {
    private static volatile RuleSet rules = RuleSet.EMPTY;
    private static volatile Map<String, StyleDef> styles = Map.of();
    private static volatile String summary = "not loaded";

    private RulesLoader() {}

    static void register(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) RulesLoader::reload);
    }

    public static RuleSet rules() {
        return rules;
    }

    public static StyleDef style() {
        Map<String, StyleDef> s = styles;
        StyleDef st = s.get(StatscopeConfig.STYLE.get());
        if (st == null) st = s.get("hybrid");
        return st != null ? st : StyleDef.DEFAULT;
    }

    public static String styleId() {
        return styles.containsKey(StatscopeConfig.STYLE.get()) ? StatscopeConfig.STYLE.get() : "hybrid";
    }

    /** Ids of all loaded styles in the order of the style switch key (phase 5). */
    public static List<String> styleIds() {
        return com.drehverschluss.statscope.core.style.StyleOrder.order(styles.keySet());
    }

    /** The style with this id, or null. */
    public static StyleDef style(String id) {
        return styles.get(id);
    }

    public static String summary() {
        return summary;
    }

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get().resolve(Statscope.MODID);
    }

    /** Reads everything again and drops the tooltip cache. */
    public static synchronized void reload(ResourceManager rm) {
        List<String> problems = new ArrayList<>();
        Consumer<String> log = msg -> {
            problems.add(msg);
            Statscope.LOGGER.warn("Statscope: {}", msg);
        };
        RuleSet.Builder b = new RuleSet.Builder();
        Map<ResourceLocation, Resource> found = new java.util.TreeMap<>(rm.listResources("statscope/rules", p -> p.getPath().endsWith(".json")));
        for (Map.Entry<ResourceLocation, Resource> en : found.entrySet()) {
            JsonElement json = read(en.getValue(), en.getKey().toString(), log);
            if (json != null) b.add(en.getKey().toString(), json, log);
        }
        for (Path p : configFiles("rules")) {
            JsonElement json = read(p, log);
            if (json != null) b.add("config/statscope/rules/" + p.getFileName(), json, log);
        }
        Map<String, StyleDef> st = new LinkedHashMap<>();
        Map<ResourceLocation, Resource> foundStyles = new java.util.TreeMap<>(rm.listResources("statscope/styles", p -> p.getPath().endsWith(".json")));
        for (Map.Entry<ResourceLocation, Resource> en : foundStyles.entrySet()) {
            JsonElement json = read(en.getValue(), en.getKey().toString(), log);
            if (json != null) st.put(styleId(en.getKey().getPath()), StyleDef.parse(en.getKey().toString(), json, log));
        }
        for (Path p : configFiles("styles")) {
            JsonElement json = read(p, log);
            if (json != null) st.put(styleId(p.getFileName().toString()), StyleDef.parse("config/statscope/styles/" + p.getFileName(), json, log));
        }
        rules = b.build();
        styles = Map.copyOf(st);
        summary = b.files() + " rule files (" + rules.size() + " line rules), " + st.size() + " styles " + st.keySet()
            + (problems.isEmpty() ? "" : ", " + problems.size() + " problems (see log)");
        Statscope.LOGGER.info("Statscope: loaded {}", summary);
        TooltipHandler.invalidate();
    }

    private static String styleId(String path) {
        String f = path.substring(path.lastIndexOf('/') + 1);
        return f.endsWith(".json") ? f.substring(0, f.length() - 5) : f;
    }

    private static List<Path> configFiles(String sub) {
        Path dir = configDir().resolve(sub);
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            Statscope.LOGGER.warn("Statscope: cannot list {}: {}", dir, e.toString());
            return List.of();
        }
    }

    private static JsonElement read(Resource r, String name, Consumer<String> log) {
        try (Reader reader = r.openAsReader()) {
            return JsonParser.parseReader(reader);
        } catch (Exception e) {
            log.accept(name + ": cannot be read: " + e.getMessage() + " (file skipped)");
            return null;
        }
    }

    private static JsonElement read(Path p, Consumer<String> log) {
        try {
            return JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.accept("config/statscope/" + p.getParent().getFileName() + "/" + p.getFileName() + ": cannot be read: " + e.getMessage() + " (file skipped)");
            return null;
        }
    }
}
