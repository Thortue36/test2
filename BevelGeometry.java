// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometrie des bords arrondis (chanfreins a 45 degres) d'un cube unitaire [0,1]^3.
 * Classe PURE (aucune dependance a Minecraft), donc testable seule.
 *
 * Principe : une arete entre deux faces exposees est remplacee par un biseau. Chaque face
 * rogne r sur ses cotes biseautes et dessine sa moitie du biseau (UV prolonges naturellement).
 * Aux coins ou trois aretes biseautees se rejoignent, chaque face dessine son bout de triangle
 * de coin (le triangle central est dessine par la face d'axe x). Quand un biseau se termine
 * contre un bloc voisin plein, un petit triangle de fermeture (bouchon) evite de voir a
 * travers.
 *
 * Une arete n'est biseautee que si les deux faces ET la diagonale sont "ouvertes" (air, eau,
 * lave...) et que ses extremites sont propres (voir chamfers()).
 */
public final class BevelGeometry {
    private BevelGeometry() {}

    private static final float EPS = 1e-4f;

    /** Un polygone de sortie (triangle ou quad). n = 3 ou 4. */
    public static final class Poly {
        public final int n;
        public final float[] pos = new float[12];
        public final float[] uv = new float[8];
        /** indice (0..3) du sommet d'origine le plus proche, pour recopier couleur/lumiere. */
        public final int[] src = new int[4];
        Poly(int n) { this.n = n; }
    }

    /** Une face unitaire d'un cube : quad dont les 4 sommets sont les 4 coins d'une face. */
    public static final class Face {
        public int axis, sign;      // axe 0..2, sign +1 (plan x=1) ou -1 (plan x=0)
        public int t1, t2;          // axes tangents (t1 < t2)
        public final float[] pos = new float[12];
        public final float[] uv = new float[8];
        final int[] corner = new int[4]; // corner[i*2+j] = indice du sommet au coin (i,j)

        /** @return null si le quad n'est pas exactement une face pleine du cube unitaire */
        public static Face fromQuad(float[] pos12, float[] uv8) {
            for (int a = 0; a < 3; a++) {
                float v = pos12[a];
                if (!(near(v, 0) || near(v, 1))) continue;
                boolean same = true;
                for (int k = 1; k < 4; k++) if (Math.abs(pos12[k * 3 + a] - v) > EPS) same = false;
                if (!same) continue;
                Face f = new Face();
                f.axis = a;
                f.sign = near(v, 1) ? 1 : -1;
                int[] t = tangents(a);
                f.t1 = t[0];
                f.t2 = t[1];
                java.util.Arrays.fill(f.corner, -1);
                for (int k = 0; k < 4; k++) {
                    float p = pos12[k * 3 + f.t1], q = pos12[k * 3 + f.t2];
                    if (!(near(p, 0) || near(p, 1)) || !(near(q, 0) || near(q, 1))) return null;
                    int idx = (near(p, 1) ? 2 : 0) + (near(q, 1) ? 1 : 0);
                    if (f.corner[idx] != -1) return null;
                    f.corner[idx] = k;
                }
                System.arraycopy(pos12, 0, f.pos, 0, 12);
                System.arraycopy(uv8, 0, f.uv, 0, 8);
                return f;
            }
            return null;
        }

        float uAt(float p, float q, int comp) {
            float c00 = uv[corner[0] * 2 + comp], c01 = uv[corner[1] * 2 + comp];
            float c10 = uv[corner[2] * 2 + comp], c11 = uv[corner[3] * 2 + comp];
            return (1 - p) * (1 - q) * c00 + (1 - p) * q * c01 + p * (1 - q) * c10 + p * q * c11;
        }
    }

    // ---------------------------------------------------------------- aretes

    /** open : 27 booleens, index (dx+1)*9 + (dy+1)*3 + (dz+1). @return 12 booleens (aretes). */
    public static boolean[] chamfers(boolean[] open) {
        boolean[] c = new boolean[12];
        int[][] pairs = {{0, 1}, {0, 2}, {1, 2}};
        for (int[] pr : pairs)
            for (int sa = -1; sa <= 1; sa += 2)
                for (int sb = -1; sb <= 1; sb += 2) {
                    int[] va = unit(pr[0], sa), vb = unit(pr[1], sb);
                    c[edge(pr[0], sa, pr[1], sb)] = open(open, va) && open(open, vb)
                            && open(open, new int[]{va[0] + vb[0], va[1] + vb[1], va[2] + vb[2]});
                }
        boolean changed;
        do {
            changed = false;
            for (int[] pr : pairs)
                for (int sa = -1; sa <= 1; sa += 2)
                    for (int sb = -1; sb <= 1; sb += 2) {
                        int e = edge(pr[0], sa, pr[1], sb);
                        if (!c[e]) continue;
                        int cAxis = 3 - pr[0] - pr[1];
                        for (int end = -1; end <= 1; end += 2) {
                            if (!open(open, unit(cAxis, end))) continue; // bout contre un bloc plein : ok
                            // face du bout exposee -> il faut un coin complet
                            if (!(c[edge(pr[0], sa, cAxis, end)] && c[edge(pr[1], sb, cAxis, end)])) {
                                c[e] = false;
                                changed = true;
                                break;
                            }
                        }
                    }
        } while (changed);
        return c;
    }

    // ---------------------------------------------------------------- face

    /** Cette face est-elle concernee par au moins un chanfrein ? */
    public static boolean faceHasChamfer(Face f, boolean[] cham) {
        int[] t = {f.t1, f.t2};
        for (int k = 0; k < 2; k++)
            for (int s = -1; s <= 1; s += 2)
                if (cham[edge(f.axis, f.sign, t[k], s)]) return true;
        return false;
    }

    /** @return polygones : [0] = la face rognee, puis biseaux / coins / bouchons. */
    public static List<Poly> process(Face f, boolean[] open, boolean[] cham, float r) {
        List<Poly> out = new ArrayList<>();
        final int A = f.axis, sa = f.sign, T1 = f.t1, T2 = f.t2;
        final int[] T = {T1, T2};
        final float pa = sa > 0 ? 1f : 0f;

        // chanfrein present sur chaque cote : side[k][0]=bas(-1) side[k][1]=haut(+1)
        boolean[][] side = new boolean[2][2];
        for (int k = 0; k < 2; k++)
            for (int s = 0; s < 2; s++)
                side[k][s] = cham[edge(A, sa, T[k], s == 0 ? -1 : 1)];

        // 1) face rognee
        Poly face = new Poly(4);
        for (int v = 0; v < 4; v++) {
            float p = f.pos[v * 3 + T1], q = f.pos[v * 3 + T2];
            float np = near(p, 1) ? (side[0][1] ? 1 - r : 1) : (side[0][0] ? r : 0);
            float nq = near(q, 1) ? (side[1][1] ? 1 - r : 1) : (side[1][0] ? r : 0);
            for (int k = 0; k < 3; k++) face.pos[v * 3 + k] = f.pos[v * 3 + k];
            face.pos[v * 3 + T1] = np;
            face.pos[v * 3 + T2] = nq;
            face.uv[v * 2] = f.uAt(np, nq, 0);
            face.uv[v * 2 + 1] = f.uAt(np, nq, 1);
            face.src[v] = v;
        }
        out.add(face);

        // 2) demi-biseaux (+ bouchons)
        for (int k = 0; k < 2; k++) {
            int B = T[k], Caxis = T[1 - k];
            for (int s = -1; s <= 1; s += 2) {
                if (!side[k][s > 0 ? 1 : 0]) continue;
                float pbEdge = s > 0 ? 1 : 0, pbIn = s > 0 ? 1 - r : r, mb = s > 0 ? 1 - r / 2 : r / 2;
                float ma = pa - sa * r / 2;
                float[] cv = new float[2];
                for (int e = -1; e <= 1; e += 2) {
                    boolean exposed = open(open, unit(Caxis, e));
                    cv[e > 0 ? 1 : 0] = exposed ? (e > 0 ? 1 - r : r) : (e > 0 ? 1f : 0f);
                }
                float[][] pts = {
                    p3(A, pa, B, pbIn, Caxis, cv[0]),
                    p3(A, pa, B, pbIn, Caxis, cv[1]),
                    p3(A, ma, B, mb, Caxis, cv[1]),
                    p3(A, ma, B, mb, Caxis, cv[0])};
                float[] outward = vec(A, sa, B, s);
                out.add(make(f, pts, 4, outward));

                // bouchons : seule la face d'axe le plus bas s'en charge
                if (A < B) {
                    for (int e = -1; e <= 1; e += 2) {
                        if (open(open, unit(Caxis, e))) continue;
                        float ce = e > 0 ? 1f : 0f;
                        float[][] cap = {
                            p3(A, pa, B, pbEdge, Caxis, ce),
                            p3(A, pa, B, pbIn, Caxis, ce),
                            p3(A, pa - sa * r, B, pbEdge, Caxis, ce)};
                        float[] o = new float[3];
                        o[Caxis] = -e;
                        out.add(make(f, cap, 3, o));
                    }
                }
            }
        }

        // 3) coins : triangle de coin de cette face (+ triangle central si axe 0)
        for (int s1 = -1; s1 <= 1; s1 += 2)
            for (int s2 = -1; s2 <= 1; s2 += 2) {
                if (!(side[0][s1 > 0 ? 1 : 0] && side[1][s2 > 0 ? 1 : 0])) continue;
                float in1 = s1 > 0 ? 1 - r : r, in2 = s2 > 0 ? 1 - r : r;
                float m1 = s1 > 0 ? 1 - r / 2 : r / 2, m2 = s2 > 0 ? 1 - r / 2 : r / 2;
                float ma = pa - sa * r / 2, mAin = pa - sa * r;
                float[] cf = p3(A, pa, T1, in1, T2, in2);
                float[] mfg = p3(A, ma, T1, m1, T2, in2);
                float[] mfh = p3(A, ma, T1, in1, T2, m2);
                float[] mgh = p3(A, mAin, T1, m1, T2, m2);
                float[] o = new float[3];
                o[A] = sa; o[T1] = s1; o[T2] = s2;
                out.add(make(f, new float[][]{cf, mfg, mfh}, 3, o));
                if (A == 0) out.add(make(f, new float[][]{mfg, mgh, mfh}, 3, o));
            }
        return out;
    }

    // ---------------------------------------------------------------- utilitaires

    private static Poly make(Face f, float[][] pts, int n, float[] outward) {
        // orientation : normale (v1-v0)x(v2-v0) dans le sens de 'outward'
        float[] a = pts[0], b = pts[1], c = pts[2];
        float[] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float[] w = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
        float nx = u[1] * w[2] - u[2] * w[1], ny = u[2] * w[0] - u[0] * w[2], nz = u[0] * w[1] - u[1] * w[0];
        boolean flip = nx * outward[0] + ny * outward[1] + nz * outward[2] < 0;
        Poly p = new Poly(n);
        for (int i = 0; i < 4; i++) {
            int j = i < n ? i : n - 1;                 // triangle : le dernier sommet est repete
            if (flip) j = (n - 1) - j;
            float[] v = pts[j];
            for (int k = 0; k < 3; k++) p.pos[i * 3 + k] = v[k];
            float tp = v[f.t1], tq = v[f.t2];
            p.uv[i * 2] = f.uAt(tp, tq, 0);
            p.uv[i * 2 + 1] = f.uAt(tp, tq, 1);
            p.src[i] = f.corner[(tp > 0.5f ? 2 : 0) + (tq > 0.5f ? 1 : 0)];
        }
        return p;
    }

    private static float[] p3(int ax1, float v1, int ax2, float v2, int ax3, float v3) {
        float[] p = new float[3];
        p[ax1] = v1; p[ax2] = v2; p[ax3] = v3;
        return p;
    }

    private static float[] vec(int ax1, int s1, int ax2, int s2) {
        float[] v = new float[3];
        v[ax1] = s1; v[ax2] = s2;
        return v;
    }

    static int[] unit(int axis, int sign) {
        int[] u = new int[3];
        u[axis] = sign;
        return u;
    }

    private static boolean open(boolean[] o, int[] d) {
        return o[(d[0] + 1) * 9 + (d[1] + 1) * 3 + (d[2] + 1)];
    }

    static int edge(int ax1, int s1, int ax2, int s2) {
        if (ax1 > ax2) { int t = ax1; ax1 = ax2; ax2 = t; t = s1; s1 = s2; s2 = t; }
        int pi = (ax1 == 0 && ax2 == 1) ? 0 : (ax1 == 0 && ax2 == 2) ? 1 : 2;
        return pi * 4 + (s1 > 0 ? 2 : 0) + (s2 > 0 ? 1 : 0);
    }

    private static int[] tangents(int axis) {
        return axis == 0 ? new int[]{1, 2} : axis == 1 ? new int[]{0, 2} : new int[]{0, 1};
    }

    private static boolean near(float a, float b) { return Math.abs(a - b) < EPS; }
}
