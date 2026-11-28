// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft.client;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import trianglecraft.BevelGeometry;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Entoure le modele d'un bloc plein pour arrondir (biseauter) ses aretes exposees.
 *
 * On ne depend pas de l'interface interne de BlockStateModel : le modele est enveloppe par un
 * proxy dynamique qui laisse tout passer sauf emitQuads(...), ou l'on intercepte les quads
 * emis (pushTransform), on rogne les faces et on emet les biseaux a la suite.
 */
public final class RoundedModels {
    private RoundedModels() {}

    private static boolean warned = false;

    public static BlockStateModel wrap(BlockStateModel model, BlockState state) {
        try {
            if (!isFullCube(state)) {
                Diag.notFull.incrementAndGet();
                return model;
            }
            Diag.wrapped.incrementAndGet();
            InvocationHandler h = new Handler(model, blockId(state));
            return (BlockStateModel) Proxy.newProxyInstance(
                    BlockStateModel.class.getClassLoader(), new Class<?>[]{BlockStateModel.class}, h);
        } catch (Throwable t) {
            Diag.error(t);
            if (!warned) {
                warned = true;
                System.err.println("[TriangleCraft] Bords arrondis indisponibles pour certains blocs : " + t);
            }
            return model;
        }
    }

    /** Identifiant du bloc ("minecraft:stone") lu dans Block.toString(), ou null. */
    private static String blockId(BlockState state) {
        try {
            Matcher m = Pattern.compile("Block\\{([^}]+)}").matcher(String.valueOf(state.getBlock()));
            return m.find() ? m.group(1) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------ test "cube plein"

    private static volatile Method fullBlockDirect, collisionShape, isShapeFull;
    private static volatile boolean resolved;

    /** Collision pleine = cube complet. Par reflexion : tolere un renommage futur. */
    private static boolean isFullCube(BlockState state) throws ReflectiveOperationException {
        if (!resolved) resolve(state);
        if (fullBlockDirect != null) {
            return (boolean) fullBlockDirect.invoke(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }
        if (collisionShape != null && isShapeFull != null) {
            Object shape = collisionShape.invoke(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            return (boolean) isShapeFull.invoke(null, shape);
        }
        return false;
    }

    private static synchronized void resolve(BlockState state) {
        if (resolved) return;
        Class<?> sc = state.getClass();
        fullBlockDirect = find(sc, "isCollisionShapeFullBlock", 2);
        if (fullBlockDirect != null) {
            Diag.fullCubeMethod = "BlockState.isCollisionShapeFullBlock";
        } else {
            collisionShape = find(sc, "getCollisionShape", 2);
            isShapeFull = find(Block.class, "isShapeFullBlock", 1);
            if (collisionShape != null && isShapeFull != null) {
                Diag.fullCubeMethod = "Block.isShapeFullBlock(getCollisionShape)";
            } else {
                System.err.println("[TriangleCraft] Test de cube plein introuvable : bords arrondis inactifs.");
            }
        }
        resolved = true;
    }

    private static Method find(Class<?> c, String name, int params) {
        for (Method m : c.getMethods())
            if (m.getName().equals(name) && m.getParameterCount() == params) return m;
        return null;
    }

    // ------------------------------------------------------------ proxy

    private static final class Handler implements InvocationHandler {
        private final Object target;
        private final String blockId;

        Handler(Object target, String blockId) {
            this.target = target;
            this.blockId = blockId;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getName().equals("emitQuads") && args != null && args.length == 6
                    && args[0] instanceof QuadEmitter && args[1] instanceof BlockGetter && args[2] instanceof BlockPos) {
                Settings s = Settings.get();
                if (s.bevel && s.radius() > 0.005f && !s.isExcluded(blockId)) {
                    emitRounded(method, args, s);
                    return null;
                }
            }
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        private void emitRounded(Method method, Object[] args, Settings s) throws Throwable {
            final QuadEmitter emitter = (QuadEmitter) args[0];
            final Ctx ctx = new Ctx((BlockGetter) args[1], (BlockPos) args[2], s.fluids, s.skipWaterline);
            final float r = s.radius();
            final List<Runnable> extras = new ArrayList<>();
            Diag.emits.incrementAndGet();

            emitter.pushTransform(q -> {
                try {
                    float[] pos = new float[12], uv = new float[8];
                    for (int i = 0; i < 4; i++) {
                        pos[i * 3] = q.x(i);
                        pos[i * 3 + 1] = q.y(i);
                        pos[i * 3 + 2] = q.z(i);
                        uv[i * 2] = q.u(i);
                        uv[i * 2 + 1] = q.v(i);
                    }
                    BevelGeometry.Face face = BevelGeometry.Face.fromQuad(pos, uv);
                    if (face == null) return true;
                    boolean[] cham = ctx.chamfers();
                    if (cham == null || !BevelGeometry.faceHasChamfer(face, cham)) return true;

                    List<BevelGeometry.Poly> polys = BevelGeometry.process(face, ctx.open, cham, r);

                    // proprietes du quad d'origine, recopiees sur les quads supplementaires
                    final var atlas = q.atlas();
                    final var layer = q.chunkLayer();
                    final boolean animated = q.animated();
                    final var ao = q.ambientOcclusion();
                    final boolean emissive = q.emissive();
                    final var shade = q.shadeMode();
                    final var shadeDir = q.shadeDirectionOverride();
                    final int tint = q.tintIndex();
                    final int tag = q.tag();
                    final var nominal = q.nominalFace();
                    final int[] colors = {q.color(0), q.color(1), q.color(2), q.color(3)};
                    final int[] light = {q.lightmap(0), q.lightmap(1), q.lightmap(2), q.lightmap(3)};

                    // [0] : la face rognee, modifiee sur place
                    BevelGeometry.Poly first = polys.get(0);
                    for (int i = 0; i < 4; i++) {
                        q.pos(i, first.pos[i * 3], first.pos[i * 3 + 1], first.pos[i * 3 + 2]);
                        q.uv(i, first.uv[i * 2], first.uv[i * 2 + 1]);
                    }
                    final List<BevelGeometry.Poly> more = polys.subList(1, polys.size());
                    if (!more.isEmpty()) {
                        Diag.bevelled.incrementAndGet();
                        Diag.extraQuads.addAndGet(more.size());
                        extras.add(() -> {
                            for (BevelGeometry.Poly p : more) {
                                emitter.atlas(atlas);
                                emitter.chunkLayer(layer);
                                emitter.animated(animated);
                                emitter.ambientOcclusion(ao);
                                emitter.emissive(emissive);
                                emitter.shadeMode(shade);
                                emitter.shadeDirectionOverride(shadeDir);
                                emitter.tintIndex(tint);
                                emitter.tag(tag);
                                emitter.nominalFace(nominal);
                                for (int i = 0; i < 4; i++) {
                                    emitter.pos(i, p.pos[i * 3], p.pos[i * 3 + 1], p.pos[i * 3 + 2]);
                                    emitter.uv(i, p.uv[i * 2], p.uv[i * 2 + 1]);
                                    emitter.color(i, colors[p.src[i]]);
                                    emitter.lightmap(i, light[p.src[i]]);
                                }
                                emitter.emit();
                            }
                        });
                    }
                } catch (RuntimeException e) {
                    Diag.error(e);   // on garde le quad tel quel
                }
                return true;
            });
            try {
                method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            } finally {
                emitter.popTransform();
            }
            for (Runnable x : extras) x.run();
        }
    }

    // ------------------------------------------------------------ voisinage

    /** Voisinage d'un bloc, calcule a la demande. */
    private static final class Ctx {
        final BlockGetter level;
        final BlockPos pos;
        final boolean fluids, skipWaterline;
        final boolean[] open = new boolean[27];
        boolean[] cham;
        boolean done;

        Ctx(BlockGetter level, BlockPos pos, boolean fluids, boolean skipWaterline) {
            this.level = level; this.pos = pos; this.fluids = fluids; this.skipWaterline = skipWaterline;
        }

        boolean[] chamfers() {
            if (done) return cham;
            done = true;
            boolean any = false;
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockState st = level.getBlockState(pos.offset(dx, dy, dz));
                        boolean o = st.isAir();
                        if (!o && fluids && st.getBlock() instanceof LiquidBlock) {
                            // en surface (air au-dessus) : on n'arrondit pas, sinon la surface
                            // du liquide aurait un trou a cet endroit
                            o = !skipWaterline
                                    || level.getBlockState(pos.offset(dx, dy + 1, dz)).getBlock() instanceof LiquidBlock;
                        }
                        open[(dx + 1) * 9 + (dy + 1) * 3 + (dz + 1)] = o;
                        any |= o;
                    }
            cham = any ? BevelGeometry.chamfers(open) : null;
            return cham;
        }
    }
}
