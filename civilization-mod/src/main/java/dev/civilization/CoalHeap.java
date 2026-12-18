package dev.civilization;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Loose coal at rest. Every heap is one surface, the highest of its mounds: a mound is a flat top over a rectangle whose
 * flanks fall at coal's steep angle of repose. Over that surface lies a bed of slack, and on it lumps broken along the
 * coal's cleat into rough blocks, a quarter sunk, tilted to the slope and turned at random, faced from the painted lump
 * sheet `textures/block/coal_lumps.png`. A ground pile, the bays of a Hearth, a shovel's load and a falling chunk are
 * all heaps; raw coal from the face still carries pieces of its rock partings, which preparation screens out.
 * Coordinates are model units, sixteen to a block; faces come out in blocks.
 */
public final class CoalHeap {
    /** Visible levels of a heap. A ground pile shows one per eight raw units. */
    public static final int LEVELS = 8;
    /** A ground pile's height at each level, in model units. */
    public static final float[] PILE = {0, 2.5f, 3.5f, 4.5f, 5.5f, 6.5f, 7.5f, 8.5f, 9.5f};
    /** Rise per run of a heap's flanks, about fifty degrees: lump coal stands steep. */
    public static final float SLOPE = 1.2f;
    /** Lumps sit on a grid this fine, sixteen units to six cells so the grids of neighbouring piles meet. */

    /** A flat top over x0..x1, z0..z1 at `height` above the heap's floor. */
    public record Mound(float x0, float z0, float x1, float z1, float height) {
        float at(float x, float z) {
            float dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
            return height - SLOPE * (float)Math.sqrt(dx * dx + dz * dz);
        }
    }
    /** A face's four corners in blocks, wound counter-clockwise seen from outside (the last repeats the third on a
     *  triangle), each corner's place in the lump sheet as fractions, its outward normal and each corner's brightness. */
    public record Face(Vector3f[] corners, float[] uv, Vector3f normal, float[] shade) {}

    /** Panels of the lump sheet: ten coal faces and two of shale in 24-texel squares, two of slack in 32. */
    private static final int SHEET = 128, PANEL = 24, SLACK = 32;
    private static final int[][] COAL = new int[10][], SHALE = {{0, 48}, {24, 48}}, BEDS = {{48, 48}, {80, 48}};
    static { for (int i = 0; i < 10; i++) COAL[i] = new int[]{PANEL * (i % 5), PANEL * (i / 5)}; }

    private final List<Mound> mounds;
    private final float x0, z0, x1, z1, floor;
    /** Slack lies in square columns two units across, finer under a small heap, with its top half a column below the
     *  surface; lumps lie a column and a third apart. */
    private final float column, bed, spacing;
    private final boolean raw;
    private final long seed;
    private final List<Face> faces = new ArrayList<>();

    private CoalHeap(List<Mound> mounds, float x0, float z0, float x1, float z1, float floor, boolean raw, long seed) {
        this.mounds = mounds; this.x0 = x0; this.z0 = z0; this.x1 = x1; this.z1 = z1; this.floor = floor; this.raw = raw; this.seed = seed;
        column = Math.min(2, Math.min(x1 - x0, z1 - z0) / 4); bed = column / 2; spacing = column * 4 / 3;
    }

    /** The faces of the coal lying over x0..x1, z0..z1 on `floor`, its surface the highest of `mounds`. `raw` coal from
     *  the face comes in lumps of every size with some shale; prepared Coal is screened to even lumps. */
    public static List<Face> lay(List<Mound> mounds, float x0, float z0, float x1, float z1, float floor, boolean raw, long seed) {
        var heap = new CoalHeap(mounds, x0, z0, x1, z1, floor, raw, seed);
        heap.bed(); heap.lumps();
        return List.copyOf(heap.faces);
    }

    /** A Hearth bay or other store over x0..x1, z0..z1 from `floor` to its rim at `rim`, filled to `level` of
     *  {@link #LEVELS}: level with the rim when full, under a crown that rises above it. */
    public static List<Face> store(float x0, float z0, float x1, float z1, float floor, float rim, int level, long seed) {
        if (level <= 0) return List.of();
        float line = (rim - floor) * level / LEVELS, crown = Math.min(4, line), inset = crown / SLOPE + 1;
        return lay(List.of(new Mound(x0, z0, x1, z1, line), new Mound(x0 + inset, z0 + inset, x1 - inset, z1 - inset, line + crown)),
                x0, z0, x1, z1, floor, false, seed);
    }

    float surface(float x, float z) {
        float h = 0;
        for (var m : mounds) h = Math.max(h, m.at(x, z));
        return h;
    }

    /** Slack under the lumps, in columns, so no floor shows between them. */
    private void bed() {
        var rng = new java.util.Random(seed);
        for (float x = x0; x < x1 - .01f; x += column) for (float z = z0; z < z1 - .01f; z += column) {
            float w = Math.min(column, x1 - x), d = Math.min(column, z1 - z), h = slack(x + w / 2, z + d / 2);
            if (h <= .25f) continue;
            int[] panel = BEDS[rng.nextInt(BEDS.length)];
            float top = floor + h;
            face(List.of(new Vector3f(x, top, z), new Vector3f(x, top, z + d), new Vector3f(x + w, top, z + d), new Vector3f(x + w, top, z)), panel, SLACK, .8f, rng);
            // A side shows where the neighbouring column is lower, inside the heap or beyond its edge.
            side(x + w, z, x + w, z + d, h, slack(x + w + column / 2, z + d / 2), panel, rng);
            side(x, z + d, x, z, h, slack(x - column / 2, z + d / 2), panel, rng);
            side(x + w, z + d, x, z + d, h, slack(x + w / 2, z + d + column / 2), panel, rng);
            side(x, z, x + w, z, h, slack(x + w / 2, z - column / 2), panel, rng);
        }
    }
    private float slack(float x, float z) { return Math.max(0, surface(x, z) - bed); }
    /** The top of the slack column holding a point. */
    private float bedUnder(float x, float z) {
        float cx = x0 + (float)Math.floor((x - x0) / column) * column, cz = z0 + (float)Math.floor((z - z0) / column) * column;
        return slack(cx + Math.min(column, x1 - cx) / 2, cz + Math.min(column, z1 - cz) / 2);
    }
    private void side(float ax, float az, float bx, float bz, float h, float below, int[] panel, java.util.Random rng) {
        if (below >= h - .01f) return;
        float lo = floor + below, hi = floor + h;
        face(List.of(new Vector3f(ax, lo, az), new Vector3f(ax, hi, az), new Vector3f(bx, hi, bz), new Vector3f(bx, lo, bz)), panel, SLACK, .8f, rng);
    }

    /** Lumps on a jittered grid, a second finer course filling between them. */
    private void lumps() {
        var rng = new java.util.Random(seed * 31 + 7);
        for (int pass = 0; pass < 2; pass++) {
            float offset = pass * spacing / 2;
            for (float gx = x0 + offset; gx < x1; gx += spacing) for (float gz = z0 + offset; gz < z1; gz += spacing) {
                float x = gx + rng.nextFloat() * spacing, z = gz + rng.nextFloat() * spacing;
                if (x >= x1 || z >= z1) { rng.nextLong(); continue; }
                float h = surface(x, z);
                if (h < .75f || pass == 1 && rng.nextFloat() < .35f) { rng.nextLong(); continue; }
                float size = raw ? 1.5f + 3f * (float)Math.pow(rng.nextFloat(), 1.6) : 2f + rng.nextFloat();
                if (pass == 1) size *= .7f;
                // A small heap, such as a shovel's load, is made of small lumps.
                lump(x, z, h, Math.min(size, Math.min(x1 - x0, z1 - z0) / 3), rng);
            }
        }
    }

    /** A lump broken from the seam: a rough block with two to four of its corners sheared off, so it shows a few
     *  large faces and small broken facets. Each facet catches the light its own way: most stay dark, a few glint. */
    private void lump(float x, float z, float h, float size, java.util.Random rng) {
        float a = size / 2, b = size * (.65f + .35f * rng.nextFloat()) / 2, c = size * (.6f + .35f * rng.nextFloat()) / 2;
        List<List<Vector3f>> body = new ArrayList<>();
        float[][] corners = {{-a, -c, -b}, {a, -c, -b}, {a, c, -b}, {-a, c, -b}, {-a, -c, b}, {a, -c, b}, {a, c, b}, {-a, c, b}};
        for (int[] f : new int[][]{{3, 7, 6, 2}, {0, 1, 5, 4}, {0, 3, 2, 1}, {5, 6, 7, 4}, {4, 7, 3, 0}, {1, 2, 6, 5}}) {
            var face = new ArrayList<Vector3f>();
            for (int i : f) face.add(new Vector3f(corners[i][0], corners[i][1], corners[i][2]));
            body.add(face);
        }
        for (int cut = 2 + rng.nextInt(3); cut > 0; cut--) {
            var corner = new Vector3f(rng.nextBoolean() ? a : -a, rng.nextBoolean() ? c : -c, rng.nextBoolean() ? b : -b);
            var normal = new Vector3f(corner).normalize().add((rng.nextFloat() - .5f) * .6f, (rng.nextFloat() - .5f) * .6f, (rng.nextFloat() - .5f) * .6f).normalize();
            body = clip(body, normal, normal.dot(corner) * (.5f + .3f * rng.nextFloat()));
        }
        // Tilt with the slope under it, then at random.
        float e = .5f, gx = (surface(x + e, z) - surface(x - e, z)) / (2 * e), gz = (surface(x, z + e) - surface(x, z - e)) / (2 * e);
        var up = new Vector3f(-gx, 1, -gz).normalize();
        var turn = new Matrix3f().rotateY(rng.nextFloat() * 6.2832f).rotateX((rng.nextFloat() - .5f) * 1.1f).rotateZ((rng.nextFloat() - .5f) * 1.1f);
        var r = new Matrix3f().rotation(new Quaternionf().rotationTo(0, 1, 0, up.x, up.y, up.z)).mul(turn);
        // It rests on the slack under it, which a sharp crest leaves lower than the surface.
        var centre = new Vector3f(x, floor + Math.min(h, bedUnder(x, z) + c) + c * .5f, z);
        int[] panel = raw && rng.nextFloat() < .12f ? SHALE[rng.nextInt(SHALE.length)] : COAL[rng.nextInt(COAL.length)];
        for (var face : body) {
            var placed = new ArrayList<Vector3f>();
            for (var p : face) placed.add(r.transform(new Vector3f(p)).add(centre));
            if (normal(placed).y < -.5f) continue;   // underneath, on the heap
            float light = rng.nextFloat() < .3f ? 1 : .5f + .35f * rng.nextFloat();
            face(placed, panel, PANEL, light, rng);
        }
    }

    /** The part of a convex body on the near side of a plane, its cut closed by a new face. */
    private static List<List<Vector3f>> clip(List<List<Vector3f>> body, Vector3f normal, float distance) {
        var kept = new ArrayList<List<Vector3f>>(); var cut = new ArrayList<Vector3f>();
        for (var face : body) {
            var out = new ArrayList<Vector3f>();
            for (int i = 0; i < face.size(); i++) {
                var p = face.get(i); var q = face.get((i + 1) % face.size());
                float dp = normal.dot(p) - distance, dq = normal.dot(q) - distance;
                if (dp <= 0) out.add(p);
                if (dp <= 0 != dq <= 0) { var at = new Vector3f(q).sub(p).mul(dp / (dp - dq)).add(p); out.add(at); cut.add(at); }
            }
            if (out.size() >= 3) kept.add(out);
        }
        if (cut.size() >= 3) {
            // Order the cut's points round its centre, counter-clockwise seen from outside along the plane's normal.
            var centre = new Vector3f(); for (var p : cut) centre.add(p); centre.div(cut.size());
            var u = new Vector3f(cut.getFirst()).sub(centre).normalize(); var v = new Vector3f(normal).cross(u);
            cut.sort(java.util.Comparator.comparingDouble(p -> Math.atan2(new Vector3f(p).sub(centre).dot(v), new Vector3f(p).sub(centre).dot(u))));
            kept.add(cut);
        }
        return kept;
    }

    private static Vector3f normal(List<Vector3f> polygon) {
        var n = new Vector3f();
        for (int i = 0; i < polygon.size(); i++) {
            var p = polygon.get(i); var q = polygon.get((i + 1) % polygon.size());
            n.add((p.y - q.y) * (p.z + q.z), (p.z - q.z) * (p.x + q.x), (p.x - q.x) * (p.y + q.y));
        }
        return n.normalize();
    }

    /** A flat convex face from a part of `panel` at four texels a unit, `light` times as bright as a lit facet and darker
     *  where it sinks below the surface around it, as quads in a fan. */
    private void face(List<Vector3f> polygon, int[] panel, int span, float light, java.util.Random rng) {
        var n = normal(polygon); var o = polygon.getFirst();
        var u = new Vector3f(polygon.get(1)).sub(o).normalize(); var v = new Vector3f(n).cross(u);
        float[] s = new float[polygon.size()], t = new float[polygon.size()];
        float s0 = Float.MAX_VALUE, s1 = -Float.MAX_VALUE, t0 = Float.MAX_VALUE, t1 = -Float.MAX_VALUE;
        for (int i = 0; i < polygon.size(); i++) {
            var d = new Vector3f(polygon.get(i)).sub(o); s[i] = d.dot(u) * 4; t[i] = d.dot(v) * 4;
            s0 = Math.min(s0, s[i]); s1 = Math.max(s1, s[i]); t0 = Math.min(t0, t[i]); t1 = Math.max(t1, t[i]);
        }
        float scale = Math.min(1, span / Math.max(s1 - s0, t1 - t0));
        float du = panel[0] + rng.nextFloat() * (span - (s1 - s0) * scale), dv = panel[1] + rng.nextFloat() * (span - (t1 - t0) * scale);
        for (int k = 1; k + 1 < polygon.size(); k += 2) {
            int[] at = {0, k, k + 1, Math.min(k + 2, polygon.size() - 1)};
            var corners = new Vector3f[4]; var uv = new float[8]; var shade = new float[4];
            for (int i = 0; i < 4; i++) {
                var q = polygon.get(at[i]);
                float depth = floor + surface(q.x, q.z) - q.y;
                shade[i] = light * (.55f + .45f * Math.clamp(1 - depth / 2.5f, 0, 1));
                corners[i] = new Vector3f(q).div(16);
                uv[2 * i] = (du + (s[at[i]] - s0) * scale) / SHEET; uv[2 * i + 1] = (dv + (t[at[i]] - t0) * scale) / SHEET;
            }
            faces.add(new Face(corners, uv, n, shade));
        }
    }
}
