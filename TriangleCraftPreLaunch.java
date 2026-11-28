// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tourne avant le demarrage du jeu : genere le pack TriangleCraft_auto.zip a partir du
 * jeu, des mods et des packs actifs. N'utilise aucune classe interne de Minecraft, donc
 * insensible aux changements d'une version a l'autre. Ne fait jamais planter le jeu.
 */
public class TriangleCraftPreLaunch implements PreLaunchEntrypoint, ClientModInitializer {
    /**
     * Point d'entree client : charge la partie "bords arrondis" par reflexion. Si cette partie
     * est absente ou incompatible avec la version du jeu, on le dit dans les logs et le jeu
     * continue normalement (au lieu de planter).
     */
    @Override
    public void onInitializeClient() {
        try {
            Class.forName("trianglecraft.client.TriangleCraftClient").getMethod("init").invoke(null);
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            System.err.println("[TriangleCraft] Bords arrondis NON charges (le jeu continue) : " + c);
            c.printStackTrace();
        }
    }

    @Override
    public void onPreLaunch() {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            if (loader.getEnvironmentType() != EnvType.CLIENT) return;

            Path gameDir = loader.getGameDir();
            Config cfg = Config.load(loader.getConfigDir().resolve("trianglecraft.properties"));
            if (!cfg.enabled) {
                System.out.println("[TriangleCraft] Desactive dans la config.");
                return;
            }

            ModContainer mc = loader.getModContainer("minecraft")
                    .orElseThrow(() -> new IllegalStateException("conteneur minecraft introuvable"));
            List<Path> roots = new ArrayList<>(mc.getRootPaths());
            if (cfg.includeMods) {
                for (ModContainer m : loader.getAllMods()) {
                    String id = m.getMetadata().getId();
                    if (id.equals("minecraft") || id.equals("trianglecraft") || id.equals("java")) continue;
                    roots.addAll(m.getRootPaths());
                }
            }
            long t0 = System.currentTimeMillis();
            PackBuilder.run(gameDir, roots, mc.getMetadata().getVersion().getFriendlyString(), cfg);
            System.out.println("[TriangleCraft] Termine en " + (System.currentTimeMillis() - t0) / 1000 + " s.");
        } catch (Throwable t) {
            System.err.println("[TriangleCraft] Echec (le jeu continue sans le pack) :");
            t.printStackTrace();
        }
    }
}
