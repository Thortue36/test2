// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Reglages, dans config/trianglecraft.properties (crees au premier lancement). */
public final class Config {
    public boolean enabled = true;
    /** 16 px -> 16*scale px. 8 par defaut, 2 a 16. */
    public int scale = 8;
    /** 0 = couleurs d'origine exactes ; plus haut = triangles plus visibles. */
    public double blend = 0.25;
    /** Couper les coins convexes des silhouettes a 45 degres. */
    public boolean chamfer = true;
    /** Ajouter automatiquement le pack dans options.txt (en haut de la liste). */
    public boolean autoEnable = true;
    /** Inclure aussi les textures des autres mods. */
    public boolean includeMods = true;
    /** Sous-dossiers de textures a ne pas toucher (ex: font,gui). colormap est toujours exclu. */
    public String exclude = "";
    /** 0 = lu dans le jeu. Sinon force le numero de format de pack. */
    public int packFormat = 0;

    // ---- bords arrondis (modifiables en jeu avec /trianglecraft) ----
    /** Active les bords de blocs arrondis. */
    public boolean bevel = true;
    /** Taux d'arrondi, 0 a 100 (100 = biseau de 0,45 bloc). */
    public int rounding = 30;
    /** Arrondir aussi les aretes en contact avec l'eau et la lave (sinon : air seulement). */
    public boolean bevelFluids = true;
    /** Ne pas arrondir au contact de l'eau/lave en surface (evite un trou a la ligne d'eau). */
    public boolean bevelSkipWaterline = true;
    /** Blocs jamais arrondis : ids separes par des virgules, * accepte (ex: minecraft:*_leaves). */
    public String bevelExclude = "";

    public static Config load(Path file) {
        Config c = new Config();
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (IOException e) {
                System.err.println("[TriangleCraft] Lecture de la config impossible : " + e);
            }
        }
        c.enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
        c.scale = clampInt(p.getProperty("scale", "8"), 2, 16, 8);
        try { c.blend = Math.max(0, Math.min(1, Double.parseDouble(p.getProperty("blend", "0.25")))); }
        catch (NumberFormatException ignored) {}
        c.chamfer = Boolean.parseBoolean(p.getProperty("chamfer", "true"));
        c.autoEnable = Boolean.parseBoolean(p.getProperty("autoEnable", "true"));
        c.includeMods = Boolean.parseBoolean(p.getProperty("includeMods", "true"));
        c.exclude = p.getProperty("exclude", "").trim();
        c.packFormat = clampInt(p.getProperty("packFormat", "0"), 0, 100000, 0);
        c.bevel = Boolean.parseBoolean(p.getProperty("bevel", "true"));
        c.rounding = clampInt(p.getProperty("rounding", "30"), 0, 100, 30);
        c.bevelFluids = Boolean.parseBoolean(p.getProperty("bevelFluids", "true"));
        c.bevelSkipWaterline = Boolean.parseBoolean(p.getProperty("bevelSkipWaterline", "true"));
        c.bevelExclude = p.getProperty("bevelExclude", "").trim();
        if (!Files.exists(file)) c.save(file);
        return c;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                w.write("# TriangleCraft - pixels triangulaires. Redemarre le jeu apres modification.\n");
                w.write("# Active/desactive aussi dans le menu des packs de ressources (TriangleCraft_auto.zip).\n");
                w.write("enabled=" + enabled + "\n");
                w.write("# Resolution : 16 px -> 16*scale px (2 a 16)\n");
                w.write("scale=" + scale + "\n");
                w.write("# 0 = couleurs d'origine, 1 = melange fort avec les voisins (triangles plus visibles)\n");
                w.write("blend=" + blend + "\n");
                w.write("# Coins convexes coupes a 45 degres (formes symetriques)\n");
                w.write("chamfer=" + chamfer + "\n");
                w.write("# Ajoute le pack automatiquement dans options.txt\n");
                w.write("autoEnable=" + autoEnable + "\n");
                w.write("# Inclure les textures des autres mods\n");
                w.write("includeMods=" + includeMods + "\n");
                w.write("# Dossiers de textures a laisser carres, separes par des virgules (ex: font,gui)\n");
                w.write("exclude=" + exclude + "\n");
                w.write("# 0 = automatique. Sinon numero de format de pack force.\n");
                w.write("packFormat=" + packFormat + "\n");
                w.write("# --- Bords de blocs arrondis (reglables en jeu : /trianglecraft) ---\n");
                w.write("# Active les bords arrondis\n");
                w.write("bevel=" + bevel + "\n");
                w.write("# Taux d'arrondi de 0 a 100\n");
                w.write("rounding=" + rounding + "\n");
                w.write("# Arrondir aussi au contact de l'eau et de la lave (false = air seulement)\n");
                w.write("bevelFluids=" + bevelFluids + "\n");
                w.write("# Pas d'arrondi au contact de l'eau/lave en surface (evite un trou a la ligne d'eau)\n");
                w.write("bevelSkipWaterline=" + bevelSkipWaterline + "\n");
                w.write("# Blocs jamais arrondis, separes par des virgules (ex: minecraft:*_leaves,minecraft:glass)\n");
                w.write("bevelExclude=" + bevelExclude + "\n");
            }
        } catch (IOException e) {
            System.err.println("[TriangleCraft] Ecriture de la config impossible : " + e);
        }
    }

    public String signature() {
        return enabled + "|" + scale + "|" + blend + "|" + chamfer + "|" + includeMods + "|" + exclude + "|" + packFormat;
    }

    private static int clampInt(String s, int lo, int hi, int def) {
        try { return Math.max(lo, Math.min(hi, Integer.parseInt(s.trim()))); }
        catch (NumberFormatException e) { return def; }
    }
}
