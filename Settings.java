// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft.client;

import trianglecraft.Config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Reglages courants (instantane immuable, lu par les threads de rendu). */
public final class Settings {
    private static volatile Settings current = from(new Config());
    private static Path file;
    private static Config config;

    public final boolean bevel, fluids, skipWaterline;
    public final int rounding;
    private final List<Pattern> exclude;

    private Settings(Config c) {
        this.bevel = c.bevel;
        this.rounding = c.rounding;
        this.fluids = c.bevelFluids;
        this.skipWaterline = c.bevelSkipWaterline;
        List<Pattern> l = new ArrayList<>();
        for (String raw : splitList(c.bevelExclude)) l.add(glob(raw));
        this.exclude = l;
    }

    private static Settings from(Config c) { return new Settings(c); }

    public static Settings get() { return current; }

    /** Rayon du biseau en fraction de bloc : 0 a 0,45. */
    public float radius() { return rounding / 100f * 0.45f; }

    public boolean isExcluded(String id) {
        if (id == null) return false;
        for (Pattern p : exclude) if (p.matcher(id).matches()) return true;
        return false;
    }

    public static void load(Path configFile) {
        file = configFile;
        config = Config.load(configFile);
        current = from(config);
    }

    /** Modifie la config, la sauvegarde et republie les reglages. */
    public static synchronized void edit(Consumer<Config> change) {
        if (config == null) config = new Config();
        change.accept(config);
        current = from(config);
        if (file != null) config.save(file);
    }

    public static synchronized List<String> excludeList() {
        return config == null ? List.of() : splitList(config.bevelExclude);
    }

    public static List<String> splitList(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String part : s.split(",")) { String t = part.trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }

    /** minecraft:*_leaves -> regex ; sans namespace, tous les namespaces sont acceptes. */
    private static Pattern glob(String raw) {
        String g = raw.contains(":") ? raw : "*:" + raw;
        String[] parts = g.split("\\*", -1);
        StringBuilder rx = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) rx.append(".*");
            if (!parts[i].isEmpty()) rx.append(Pattern.quote(parts[i]));
        }
        return Pattern.compile(rx.toString());
    }
}
