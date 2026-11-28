// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Construit resourcepacks/TriangleCraft_auto.zip : toutes les textures (jeu de base, mods,
 * resource packs actifs d'options.txt) passees en pixels triangulaires. Ce pack est place
 * tout en haut de la liste, donc il s'applique par-dessus n'importe quel pack.
 */
public final class PackBuilder {
    public static final String PACK_NAME = "TriangleCraft_auto.zip";
    private static final Pattern TEXTURE = Pattern.compile("^assets/[^/]+/textures/.+\\.png(\\.mcmeta)?$");
    private static final int NEW_STYLE_FROM = 65; // 1.21.9+ : min_format / max_format

    private PackBuilder() {}

    /** @param baseRoots racines du jeu de base puis des mods, dans l'ordre de priorite croissante */
    public static void run(Path gameDir, List<Path> baseRoots, String mcVersion, Config cfg) throws Exception {
        Path packsDir = gameDir.resolve("resourcepacks");
        Files.createDirectories(packsDir);
        Path out = packsDir.resolve(PACK_NAME);
        Path options = gameDir.resolve("options.txt");

        List<String> enabled = Files.exists(options) ? readEnabledPacks(options) : List.of();
        List<FileSystem> opened = new ArrayList<>();
        try {
            List<Path> roots = new ArrayList<>(baseRoots);
            List<String> sigParts = new ArrayList<>();
            sigParts.add(cfg.signature());
            sigParts.add(mcVersion);
            for (String name : enabled) {
                if (!name.startsWith("file/")) continue;
                String fn = name.substring(5);
                if (fn.equals(PACK_NAME)) continue;
                Path p = packsDir.resolve(fn).normalize();
                if (!p.startsWith(packsDir.normalize())) continue;
                if (Files.isRegularFile(p) && fn.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    FileSystem fs = FileSystems.newFileSystem(p);
                    opened.add(fs);
                    for (Path r : fs.getRootDirectories()) roots.add(r);
                    sigParts.add(fn + ":" + Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis());
                } else if (Files.isDirectory(p)) {
                    roots.add(p);
                    sigParts.add(fn + ":" + dirStamp(p));
                }
            }

            Path cache = gameDir.resolve("config").resolve("trianglecraft.cache");
            String sig = sha256(String.join("\n", sigParts));
            if (Files.exists(out) && Files.exists(cache)
                    && Files.readString(cache, StandardCharsets.UTF_8).trim().equals(sig)) {
                System.out.println("[TriangleCraft] Pack a jour, rien a regenerer.");
                if (cfg.autoEnable) ensureEnabled(options);
                return;
            }

            // Fusion : le dernier a ecrire gagne (ordre de priorite)
            Pattern skip = Pattern.compile("^assets/[^/]+/textures/(?:"
                    + Stream.concat(Stream.of("colormap"), Arrays.stream(cfg.exclude.split(","))
                            .map(String::trim).filter(s -> !s.isEmpty()))
                        .map(Pattern::quote).collect(Collectors.joining("|")) + ")/.*");
            Map<String, Path> files = new TreeMap<>();
            for (Path root : roots) collect(root, files, skip);

            Path versionJson = null, packPng = null;
            for (Path root : baseRoots) {
                if (versionJson == null && Files.isRegularFile(root.resolve("version.json"))) versionJson = root.resolve("version.json");
                if (packPng == null && Files.isRegularFile(root.resolve("pack.png"))) packPng = root.resolve("pack.png");
            }
            int format = cfg.packFormat > 0 ? cfg.packFormat : readFormat(versionJson);
            if (format <= 0) {
                throw new IllegalStateException("Numero de format de pack introuvable : renseigne packFormat dans la config.");
            }

            Path tmp = packsDir.resolve(PACK_NAME + ".tmp");
            int done = 0, kept = 0;
            try (OutputStream os = Files.newOutputStream(tmp);
                 ZipOutputStream zip = new ZipOutputStream(os)) {
                put(zip, "pack.mcmeta", mcmeta(format).getBytes(StandardCharsets.UTF_8));
                if (packPng != null) {
                    byte[] ic = process(Files.readAllBytes(packPng), 4, cfg);
                    if (ic != null) put(zip, "pack.png", ic);
                }
                List<Map.Entry<String, Path>> list = new ArrayList<>(files.entrySet());
                final int CHUNK = 64;
                for (int i = 0; i < list.size(); i += CHUNK) {
                    List<Map.Entry<String, Path>> part = list.subList(i, Math.min(list.size(), i + CHUNK));
                    List<byte[][]> res = part.parallelStream().map(e -> {
                        try {
                            byte[] raw = Files.readAllBytes(e.getValue());
                            if (!e.getKey().endsWith(".png")) return new byte[][]{raw, null};
                            return new byte[][]{raw, process(raw, cfg.scale, cfg)};
                        } catch (Exception ex) {
                            return new byte[][]{null, null};
                        }
                    }).collect(Collectors.toList());
                    for (int k = 0; k < part.size(); k++) {
                        String name = part.get(k).getKey();
                        byte[][] r = res.get(k);
                        if (r[0] == null) continue;
                        if (name.endsWith(".png")) {
                            if (r[1] != null) { put(zip, name, r[1]); done++; }
                            else { put(zip, name, r[0]); kept++; }
                        } else {
                            put(zip, name, r[0]);
                        }
                    }
                }
            }
            Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
            Files.createDirectories(cache.getParent());
            Files.writeString(cache, sig, StandardCharsets.UTF_8);
            System.out.println("[TriangleCraft] " + done + " textures triangulees (" + kept
                    + " laissees telles quelles) -> " + out + " (format " + format + ")");
            if (cfg.autoEnable) ensureEnabled(options);
        } finally {
            for (FileSystem fs : opened) { try { fs.close(); } catch (IOException ignored) {} }
        }
    }

    // ---------- helpers ----------

    private static void collect(Path root, Map<String, Path> files, Pattern skip) throws IOException {
        Path assets = root.resolve("assets");
        if (!Files.isDirectory(assets)) return;
        try (Stream<Path> s = Files.walk(assets)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                if (!Files.isRegularFile(p)) continue;
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (TEXTURE.matcher(rel).matches() && !skip.matcher(rel).matches()) files.put(rel, p);
            }
        }
    }

    /** @return PNG triangule, ou null si on garde l'original (trop grand / illisible / pas une image). */
    static byte[] process(byte[] png, int wantedScale, Config cfg) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) return null;
            int s = Math.max(1, Math.min(wantedScale, Math.min(2048 / Math.max(img.getWidth(), 1),
                    16384 / Math.max(img.getHeight(), 1))));
            if (s < 2) return null;
            BufferedImage res = Triangulator.triangulate(img, s, cfg.blend, cfg.chamfer);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            ImageIO.write(res, "png", bo);
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(0L);
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    static String mcmeta(int format) {
        String desc = "\\u00a7bTriangleCraft\\u00a7r - pixels \\u00a7etriangulaires";
        String pack = format >= NEW_STYLE_FROM
                ? "\"min_format\": " + format + ", \"max_format\": " + format
                : "\"pack_format\": " + format;
        return "{\n  \"pack\": {\n    " + pack + ",\n    \"description\": \"" + desc + "\"\n  }\n}\n";
    }

    /** Lit le numero de format de ressources dans version.json du jeu (sans bibliotheque JSON). */
    static int readFormat(Path versionJson) {
        if (versionJson == null) return -1;
        try {
            String s = Files.readString(versionJson, StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"pack_version\"\\s*:\\s*(\\{[^}]*\\}|\\d+)").matcher(s);
            if (!m.find()) return -1;
            String v = m.group(1);
            Matcher n = Pattern.compile("\"resource(?:_major)?\"\\s*:\\s*(\\d+)").matcher(v);
            if (n.find()) return Integer.parseInt(n.group(1));
            if (v.matches("\\d+")) return Integer.parseInt(v);
        } catch (Exception ignored) {}
        return -1;
    }

    static List<String> readEnabledPacks(Path options) throws IOException {
        for (String line : Files.readAllLines(options, StandardCharsets.UTF_8)) {
            if (!line.startsWith("resourcePacks:")) continue;
            List<String> out = new ArrayList<>();
            Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(line);
            while (m.find()) out.add(m.group(1).replace("\\\"", "\"").replace("\\\\", "\\"));
            return out;
        }
        return List.of();
    }

    /** Ajoute le pack en fin de liste (= priorite maximale) s'il n'y est pas deja. */
    static void ensureEnabled(Path options) throws IOException {
        if (!Files.exists(options)) return;
        List<String> lines = Files.readAllLines(options, StandardCharsets.UTF_8);
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (!l.startsWith("resourcePacks:")) continue;
            if (l.contains("file/" + PACK_NAME)) return;
            int end = l.lastIndexOf(']');
            if (end < 0) return;
            String head = l.substring(0, end);
            boolean empty = head.trim().endsWith("[");
            lines.set(i, head + (empty ? "" : ",") + "\"file/" + PACK_NAME + "\"" + l.substring(end));
            changed = true;
            break;
        }
        if (changed) Files.write(options, lines, StandardCharsets.UTF_8);
    }

    private static String dirStamp(Path dir) throws IOException {
        long[] acc = {0, 0};
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                acc[0]++; acc[1] = Math.max(acc[1], a.lastModifiedTime().toMillis());
                return FileVisitResult.CONTINUE;
            }
        });
        return acc[0] + ":" + acc[1];
    }

    private static String sha256(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
