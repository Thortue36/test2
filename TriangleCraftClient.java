// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Cote client : bords arrondis (modeles de blocs) + commande /trianglecraft.
 * Appele par TriangleCraftPreLaunch.onInitializeClient() ; une erreur ici ne plante pas le jeu.
 */
public final class TriangleCraftClient {
    private TriangleCraftClient() {}

    public static void init() {
        Settings.load(FabricLoader.getInstance().getConfigDir().resolve("trianglecraft.properties"));

        try {
            ModelLoadingPlugin.register(pluginContext ->
                    pluginContext.modifyBlockModelAfterBake().register(ModelModifier.WRAP_PHASE,
                            (model, context) -> RoundedModels.wrap(model, context.state())));
        } catch (Throwable t) {
            Diag.error(t);
            System.err.println("[TriangleCraft] Enregistrement des modeles impossible : " + t);
        }
        try {
            ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> registerCommands(dispatcher));
        } catch (Throwable t) {
            Diag.error(t);
            System.err.println("[TriangleCraft] Enregistrement des commandes impossible : " + t);
        }
        System.out.println("[TriangleCraft] Partie client chargee (bords arrondis).");
    }

    // ------------------------------------------------------------ commandes

    private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommands.literal("trianglecraft");

        root.then(ClientCommands.literal("rounding")
                .then(ClientCommands.argument("pourcent", IntegerArgumentType.integer(0, 100))
                        .executes(c -> {
                            int v = IntegerArgumentType.getInteger(c, "pourcent");
                            Settings.edit(cfg -> cfg.rounding = v);
                            applyBevel(c.getSource(), "Arrondi : " + v + " %");
                            return 1;
                        })));

        root.then(ClientCommands.literal("preset")
                .then(preset("subtle", 12))
                .then(preset("normal", 30))
                .then(preset("strong", 60)));

        root.then(ClientCommands.literal("bevel")
                .then(ClientCommands.literal("on").executes(c -> {
                    Settings.edit(cfg -> cfg.bevel = true);
                    applyBevel(c.getSource(), "Bords arrondis : oui");
                    return 1;
                }))
                .then(ClientCommands.literal("off").executes(c -> {
                    Settings.edit(cfg -> cfg.bevel = false);
                    applyBevel(c.getSource(), "Bords arrondis : non");
                    return 1;
                })));

        root.then(ClientCommands.literal("fluids")
                .then(ClientCommands.literal("on").executes(c -> {
                    Settings.edit(cfg -> cfg.bevelFluids = true);
                    applyBevel(c.getSource(), "Arrondi au contact de l'eau et de la lave : oui");
                    return 1;
                }))
                .then(ClientCommands.literal("off").executes(c -> {
                    Settings.edit(cfg -> cfg.bevelFluids = false);
                    applyBevel(c.getSource(), "Arrondi au contact de l'eau et de la lave : non");
                    return 1;
                })));

        root.then(ClientCommands.literal("waterline")
                .then(ClientCommands.literal("skip").executes(c -> {
                    Settings.edit(cfg -> cfg.bevelSkipWaterline = true);
                    applyBevel(c.getSource(), "Ligne d'eau : pas d'arrondi en surface (evite les trous)");
                    return 1;
                }))
                .then(ClientCommands.literal("round").executes(c -> {
                    Settings.edit(cfg -> cfg.bevelSkipWaterline = false);
                    applyBevel(c.getSource(), "Ligne d'eau : arrondi aussi en surface");
                    return 1;
                })));

        root.then(ClientCommands.literal("exclude")
                .then(ClientCommands.literal("add")
                        .then(ClientCommands.argument("bloc", StringArgumentType.greedyString())
                                .executes(c -> {
                                    String id = StringArgumentType.getString(c, "bloc").trim();
                                    List<String> l = new ArrayList<>(Settings.excludeList());
                                    if (!l.contains(id)) l.add(id);
                                    Settings.edit(cfg -> cfg.bevelExclude = String.join(",", l));
                                    applyBevel(c.getSource(), "Exclu de l'arrondi : " + id);
                                    return 1;
                                })))
                .then(ClientCommands.literal("remove")
                        .then(ClientCommands.argument("bloc", StringArgumentType.greedyString())
                                .executes(c -> {
                                    String id = StringArgumentType.getString(c, "bloc").trim();
                                    List<String> l = new ArrayList<>(Settings.excludeList());
                                    l.remove(id);
                                    Settings.edit(cfg -> cfg.bevelExclude = String.join(",", l));
                                    applyBevel(c.getSource(), "Retire de la liste d'exclusion : " + id);
                                    return 1;
                                })))
                .then(ClientCommands.literal("list").executes(c -> {
                    List<String> l = Settings.excludeList();
                    c.getSource().sendFeedback(Component.literal(l.isEmpty()
                            ? "Aucun bloc exclu. Exemple : /trianglecraft exclude add minecraft:*_leaves"
                            : "Blocs exclus : " + String.join(", ", l)));
                    return 1;
                })));

        // pixels triangulaires : reglages du pack (pris en compte au prochain demarrage)
        root.then(ClientCommands.literal("pixels")
                .then(ClientCommands.literal("scale")
                        .then(ClientCommands.argument("valeur", IntegerArgumentType.integer(2, 16))
                                .executes(c -> {
                                    int v = IntegerArgumentType.getInteger(c, "valeur");
                                    Settings.edit(cfg -> cfg.scale = v);
                                    c.getSource().sendFeedback(Component.literal(
                                            "Resolution des textures : x" + v + ". Redemarre le jeu pour regenerer le pack."));
                                    return 1;
                                })))
                .then(ClientCommands.literal("blend")
                        .then(ClientCommands.argument("pourcent", IntegerArgumentType.integer(0, 100))
                                .executes(c -> {
                                    int v = IntegerArgumentType.getInteger(c, "pourcent");
                                    Settings.edit(cfg -> cfg.blend = v / 100.0);
                                    c.getSource().sendFeedback(Component.literal(
                                            "Melange des couleurs : " + v + " %. Redemarre le jeu pour regenerer le pack."));
                                    return 1;
                                })))
                .then(ClientCommands.literal("chamfer")
                        .then(ClientCommands.literal("on").executes(c -> {
                            Settings.edit(cfg -> cfg.chamfer = true);
                            c.getSource().sendFeedback(Component.literal(
                                    "Coins des silhouettes a 45 degres : oui. Redemarre le jeu pour regenerer le pack."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("off").executes(c -> {
                            Settings.edit(cfg -> cfg.chamfer = false);
                            c.getSource().sendFeedback(Component.literal(
                                    "Coins des silhouettes a 45 degres : non. Redemarre le jeu pour regenerer le pack."));
                            return 1;
                        }))));

        root.then(ClientCommands.literal("reload").executes(c -> {
            rebuild(c.getSource());
            c.getSource().sendFeedback(Component.literal("Chunks recharges."));
            return 1;
        }));

        root.then(ClientCommands.literal("info").executes(c -> {
            Settings s = Settings.get();
            FabricClientCommandSource src = c.getSource();
            src.sendFeedback(Component.literal("TriangleCraft - diagnostic"));
            src.sendFeedback(Component.literal("Modeles de blocs entoures : " + Diag.wrapped.get()
                    + " (non pleins, ignores : " + Diag.notFull.get() + ")"));
            src.sendFeedback(Component.literal("Test de cube plein : " + Diag.fullCubeMethod));
            src.sendFeedback(Component.literal("Blocs rendus avec arrondi : " + Diag.emits.get()
                    + ", dont biseautes : " + Diag.bevelled.get() + " (" + Diag.extraQuads.get() + " quads ajoutes)"));
            src.sendFeedback(Component.literal("Erreurs : " + Diag.errors.get()
                    + (Diag.lastError != null ? " - premiere : " + Diag.lastError : "")));
            src.sendFeedback(Component.literal("Reglages : arrondi " + (s.bevel ? "oui" : "non") + ", " + s.rounding
                    + " %, eau/lave " + (s.fluids ? "oui" : "non") + ", ligne d'eau "
                    + (s.skipWaterline ? "sans arrondi" : "arrondie")));
            return 1;
        }));

        root.executes(c -> {
            Settings s = Settings.get();
            c.getSource().sendFeedback(Component.literal(
                    "TriangleCraft - bords arrondis : " + (s.bevel ? "oui" : "non")
                            + ", arrondi : " + s.rounding + " %, eau/lave : " + (s.fluids ? "oui" : "non")
                            + "\n/trianglecraft rounding <0-100> | preset subtle|normal|strong | bevel on|off"
                            + " | fluids on|off | waterline skip|round | exclude add|remove|list"
                            + " | pixels scale|blend|chamfer | reload | info"));
            return 1;
        });
        dispatcher.register(root);
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> preset(String name, int value) {
        return ClientCommands.literal(name).executes(c -> {
            Settings.edit(cfg -> cfg.rounding = value);
            applyBevel(c.getSource(), "Preset " + name + " : arrondi " + value + " %");
            return 1;
        });
    }

    private static void applyBevel(FabricClientCommandSource source, String message) {
        rebuild(source);
        source.sendFeedback(Component.literal(message));
    }

    /** Force la reconstruction des chunks (par reflexion : tolere un renommage futur). */
    private static void rebuild(FabricClientCommandSource source) {
        try {
            Object mc = source.getClient();
            Object lr = mc.getClass().getField("levelRenderer").get(mc);
            lr.getClass().getMethod("allChanged").invoke(lr);
        } catch (ReflectiveOperationException | RuntimeException e) {
            source.sendFeedback(Component.literal("Appuie sur F3+A pour recharger les chunks."));
        }
    }
}
