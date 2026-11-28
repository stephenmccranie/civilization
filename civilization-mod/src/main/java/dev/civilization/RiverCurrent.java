package dev.civilization;

import org.joml.Vector3d;

/** The motion of a river's water, worked out from the lines rivers run along ({@link RiverFlow}). */
public final class RiverCurrent {
    private RiverCurrent() {}
    /** Blocks a second a river's water runs in mid-channel. */
    public static final double SPEED = 2;

    /**
     * The velocity of the water at (x, z) among these lines, in blocks a second: along the nearest river, turning
     * with its bends as its drawn waves do, at {@link #SPEED} in mid-channel and falling to rest at the river's
     * half-width. Water off every river is still.
     */
    public static Vector3d at(float[][] lines, double x, double z) {
        float[] line = null;
        int at = 0;
        double t = 0, d2 = Double.MAX_VALUE;
        for (float[] l : lines) {
            for (int o = 0; o + RiverFlow.POINT < l.length; o += RiverFlow.POINT) {
                double u = along(l, o, x, z), d = distance2(l, o, u, x, z);
                if (d < d2) { line = l; at = o; t = u; d2 = d; }
            }
        }
        var flow = new Vector3d();
        if (line == null) return flow;
        double half = line[at + 3] + (line[at + RiverFlow.POINT + 3] - line[at + 3]) * t, across2 = d2 / (half * half);
        if (!(across2 < 1)) return flow;
        direction(line, at, flow);
        // Near the bend between two chords of a line both are blended, as river_flow.glsl blends them
        int next = t < .5 ? at - RiverFlow.POINT : at + RiverFlow.POINT;
        if (next >= 0 && next + RiverFlow.POINT < line.length) {
            double gap = Math.sqrt(distance2(line, next, along(line, next, x, z), x, z)) - Math.sqrt(d2);
            double s = Math.clamp(gap / Math.max(half, 1), 0, 1);
            flow.lerp(direction(line, next, new Vector3d()), .5 * (1 - s * s * (3 - 2 * s)));
        }
        // A chord without length, or two that run back on each other, give the water no direction
        double length = flow.length();
        return length > 1e-9 ? flow.mul(SPEED * (1 - across2) / length) : flow.zero();
    }

    // How far along the chord starting at o the point nearest (x, z) lies, from 0 at its start to 1 at its end
    private static double along(float[] line, int o, double x, double z) {
        double abx = line[o + RiverFlow.POINT] - line[o], abz = line[o + RiverFlow.POINT + 1] - line[o + 1], len2 = abx * abx + abz * abz;
        return len2 > 0 ? Math.clamp(((x - line[o]) * abx + (z - line[o + 1]) * abz) / len2, 0, 1) : 0;
    }

    private static double distance2(float[] line, int o, double t, double x, double z) {
        double dx = line[o] + (line[o + RiverFlow.POINT] - line[o]) * t - x, dz = line[o + 1] + (line[o + RiverFlow.POINT + 1] - line[o + 1]) * t - z;
        return dx * dx + dz * dz;
    }

    // The unit direction of the chord starting at o, or nothing if it has no length
    private static Vector3d direction(float[] line, int o, Vector3d out) {
        out.set(line[o + RiverFlow.POINT] - line[o], 0, line[o + RiverFlow.POINT + 1] - line[o + 1]);
        double length = out.length();
        return length > 0 ? out.div(length) : out;
    }
}
