package dev.ellderly.venom.core;

/** One 20 Hz pendulum step, in blocks/tick. World collision is resolved by Player.move afterwards. */
public final class SwingPhysics {
    private SwingPhysics() {}

    public static final double MIN_LENGTH = 2.5;
    public static final double MAX_SPEED = 2.85;
    private static final double EPS = 1.0e-8;
    public record Motion(double x, double y, double z) {}

    public static double reel(double length, double range, boolean shorten, boolean lengthen) {
        // Short ropes reel more gently near the pivot. Holding both keys leaves the length alone.
        double delta = shorten == lengthen ? 0 : lengthen ? 0.52 : -Math.min(0.52, 0.15 + length * 0.018);
        return Math.clamp(length + delta, MIN_LENGTH, Math.max(range, MIN_LENGTH));
    }

    /** offset is chest minus anchor; wish is camera-relative horizontal input, not a camera direction. */
    public static Motion step(double x, double y, double z, double vx, double vy, double vz,
                              double length, double wishX, double wishZ, double gravity) {
        double distance = norm(x, y, z);
        double inv = distance > EPS ? 1.0 / distance : 0;
        double nx = x * inv, ny = y * inv, nz = z * inv;
        double load = Math.clamp((distance - length + 0.55) / 0.55, 0.0, 1.0);
        double inputScale = 1.0 / Math.max(1.0, Math.hypot(wishX, wishZ));
        wishX *= inputScale;
        wishZ *= inputScale;
        // In slack, the player has modest air control. Under tension W/A/S/D push along the arc.
        // Pumping is strongest as you pass UNDER the pivot, rather than when looking straight up.
        double radialInput = (wishX * nx + wishZ * nz) * load;
        double speed = norm(vx, vy, vz);
        double bottom = Math.max(0.0, -ny);
        double drive = 0.022 + load * (0.014 + 0.044 * bottom * bottom);
        // Fade forward thrust near cruising speed, but never fade a braking or steering input.
        double wx = wishX - radialInput * nx, wy = -radialInput * ny, wz = wishZ - radialInput * nz;
        double inDirectionOfTravel = speed > EPS ? Math.max(0, (wx * vx + wy * vy + wz * vz) / speed) : 0;
        double taper = Math.clamp((speed - 1.65) / (MAX_SPEED - 1.65), 0.0, 1.0) * inDirectionOfTravel;
        vx = (vx + drive * (wx - taper * vx / Math.max(EPS, speed))) * 0.997;
        vy = (vy - gravity + drive * (wy - taper * vy / Math.max(EPS, speed))) * 0.997;
        vz = (vz + drive * (wz - taper * vz / Math.max(EPS, speed))) * 0.997;

        // One-sided constraint: shortening can pull you, but slack never pushes you outward.
        // Bound the correction too, so a blocked reel/teleport cannot store a giant launch impulse.
        double px = x + vx, py = y + vy, pz = z + vz;
        double projected = norm(px, py, pz);
        if (projected > length && projected > EPS) {
            double extra = Math.max(0.0, distance - length);
            double correction = Math.max(0.0, projected - length - Math.max(0.0, extra - 0.60));
            double scale = correction / projected;
            vx -= px * scale;
            vy -= py * scale;
            vz -= pz * scale;
        }
        return limited(vx, vy, vz);
    }

    /** Unhooking carries the current velocity. No free vertical kick from tapping the key. */
    public static Motion limited(double vx, double vy, double vz) {
        double speed = norm(vx, vy, vz);
        if (!Double.isFinite(speed)) return new Motion(0, 0, 0);
        double scale = speed > MAX_SPEED ? MAX_SPEED / speed : 1.0;
        return new Motion(vx * scale, vy * scale, vz * scale);
    }

    private static double norm(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }
}
