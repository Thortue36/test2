// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft;

import java.awt.image.BufferedImage;

/**
 * Chaque pixel est coupe par UNE diagonale (/ ou \) en deux triangles rectangles
 * (haut-gauche, haut-droite, bas-gauche, bas-droite : les 4 orientations sont utilisees).
 *
 * - Diagonale : choisie pour separer au mieux les couleurs voisines.
 * - Couleur d'un triangle : melange du pixel et des voisins qu'il touche (blend).
 * - Silhouette (chamfer) : un coin convexe du contour perd son triangle de coin
 *   -> aretes a 45 degres, formes symetriques.
 */
public final class Triangulator {
    private Triangulator() {}

    public static BufferedImage triangulate(BufferedImage src, int scale, double blend, boolean chamfer) {
        final int w = src.getWidth(), h = src.getHeight(), n = w * h;
        final int[] px = src.getRGB(0, 0, w, h, null, 0, w);
        final int[] al = new int[n], R = new int[n], G = new int[n], B = new int[n];
        final boolean[] op = new boolean[n];
        for (int i = 0; i < n; i++) {
            int p = px[i];
            al[i] = p >>> 24;
            R[i] = (p >> 16) & 255;
            G[i] = (p >> 8) & 255;
            B[i] = p & 255;
            op[i] = al[i] > 0;
        }

        final float[][] cr = new float[4][n], cg = new float[4][n], cb = new float[4][n];
        final int[][] ca = new int[4][n];
        final boolean[] typeA = new boolean[n];

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                final int iN = at(x, y - 1, w, h), iS = at(x, y + 1, w, h);
                final int iW = at(x - 1, y, w, h), iE = at(x + 1, y, w, h);
                final boolean oN = op[iN], oS = op[iS], oW = op[iW], oE = op[iE];
                final boolean oNW = op[at(x - 1, y - 1, w, h)], oNE = op[at(x + 1, y - 1, w, h)];
                final boolean oSW = op[at(x - 1, y + 1, w, h)], oSE = op[at(x + 1, y + 1, w, h)];
                final boolean me = op[i];

                boolean[] cv = {
                    me && !oN && !oW && !oNW,   // 0 haut-gauche
                    me && !oN && !oE && !oNE,   // 1 haut-droite
                    me && !oS && !oW && !oSW,   // 2 bas-gauche
                    me && !oS && !oE && !oSE    // 3 bas-droite
                };
                int count = 0, cut = -1;
                for (int t = 0; t < 4; t++) if (cv[t]) { count++; cut = t; }
                if (!chamfer || count != 1) cut = -1;

                int costA = diff(R, G, B, iN, iW) + diff(R, G, B, iS, iE);
                int costB = diff(R, G, B, iN, iE) + diff(R, G, B, iS, iW);
                boolean tA = (costA == costB) ? (((x + y) & 1) == 0) : (costA < costB);
                if (cut == 0 || cut == 3) tA = true;
                if (cut == 1 || cut == 2) tA = false;
                typeA[i] = tA;

                // voisins touches par chaque triangle : 0=(N,W) 1=(N,E) 2=(S,W) 3=(S,E)
                int[][] nb = {{iN, iW}, {iN, iE}, {iS, iW}, {iS, iE}};
                for (int t = 0; t < 4; t++) {
                    int a = nb[t][0], b = nb[t][1];
                    int cnt = (op[a] ? 1 : 0) + (op[b] ? 1 : 0);
                    double mr = R[i], mg = G[i], mb = B[i];
                    if (cnt > 0) {
                        mr = ((op[a] ? R[a] : 0) + (op[b] ? R[b] : 0)) / (double) cnt;
                        mg = ((op[a] ? G[a] : 0) + (op[b] ? G[b] : 0)) / (double) cnt;
                        mb = ((op[a] ? B[a] : 0) + (op[b] ? B[b] : 0)) / (double) cnt;
                    }
                    cr[t][i] = (float) ((1 - blend) * R[i] + blend * mr);
                    cg[t][i] = (float) ((1 - blend) * G[i] + blend * mg);
                    cb[t][i] = (float) ((1 - blend) * B[i] + blend * mb);
                    ca[t][i] = (t == cut) ? 0 : al[i];
                }
            }
        }

        final int ow = w * scale, oh = h * scale;
        final int[] out = new int[ow * oh];
        for (int oy = 0; oy < oh; oy++) {
            final int cy = oy / scale, j = oy % scale;
            for (int ox = 0; ox < ow; ox++) {
                final int cx = ox / scale, i = ox % scale, ci = cy * w + cx;
                int tid;
                boolean tie;
                if (typeA[ci]) { int s = i + j + 1; tid = s < scale ? 0 : 3; tie = s == scale; }
                else { tid = i > j ? 1 : 2; tie = i == j; }
                // pixels pile sur la diagonale : donnes au triangle conserve (sinon asymetrie)
                if (tie) { int alt = 3 - tid; if (ca[alt][ci] > ca[tid][ci]) tid = alt; }
                out[oy * ow + ox] = (ca[tid][ci] << 24)
                        | (clamp(cr[tid][ci]) << 16) | (clamp(cg[tid][ci]) << 8) | clamp(cb[tid][ci]);
            }
        }
        BufferedImage res = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
        res.setRGB(0, 0, ow, oh, out, 0, ow);
        return res;
    }

    private static int at(int x, int y, int w, int h) {
        return Math.min(h - 1, Math.max(0, y)) * w + Math.min(w - 1, Math.max(0, x));
    }

    private static int diff(int[] R, int[] G, int[] B, int p, int q) {
        return Math.abs(R[p] - R[q]) + Math.abs(G[p] - G[q]) + Math.abs(B[p] - B[q]);
    }

    private static int clamp(float v) {
        int r = (int) Math.rint(v);
        return r < 0 ? 0 : Math.min(r, 255);
    }
}
