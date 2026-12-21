package dev.ellderly.venom.core;

/** Shared, deterministic combat timings, geometry and balance. All hit decisions are server-side. */
public record CombatProfile(float biomass, int cooldown, double reach, float damage, double push) {
    public static final int SWEEP_WINDUP = 6, SWEEP_RECOVERY = 9;
    public static final int PLUNGE_WINDUP = 5, PLUNGE_TIMEOUT = 36, PLUNGE_RECOVERY = 13;
    public static final double SWEEP_HALF_ANGLE = Math.toRadians(64);
    public static final double MIN_DROP = 2.0;
    private static final double FRONT_DOT = Math.cos(SWEEP_HALF_ANGLE);
    private static final CombatProfile SUIT_SWEEP = new CombatProfile(1.6F, 62, 4.5, 6, .75);
    private static final CombatProfile VENOM_SWEEP = new CombatProfile(2.2F, 48, 5.4, 9, 1.05);
    private static final CombatProfile SUIT_PLUNGE = new CombatProfile(2.8F, 125, 3.4, 8, .9);
    private static final CombatProfile VENOM_PLUNGE = new CombatProfile(3.5F, 100, 4.4, 12, 1.3);

    public static CombatProfile sweep(boolean full) { return full ? VENOM_SWEEP : SUIT_SWEEP; }
    public static CombatProfile plunge(boolean full) { return full ? VENOM_PLUNGE : SUIT_PLUNGE; }

    public boolean ready(boolean creative, float reserve, int remaining) {
        return remaining <= 0 && (creative || Float.isFinite(reserve) && reserve >= biomass);
    }

    public boolean inSweep(double x, double y, double z, double forwardX, double forwardZ) {
        double rr = x*x + z*z;
        return Math.abs(y) <= 1.6 && rr <= reach*reach
                && (rr < 1e-8 || x*forwardX + z*forwardZ >= Math.sqrt(rr)*FRONT_DOT);
    }

    public boolean inPlunge(double x, double y, double z) {
        return Math.abs(y) <= 1.55 && x*x + z*z <= reach*reach;
    }

    public float plungeDamage(double radialDistance) {
        return damage * (float) (1 - .45 * Math.clamp(radialDistance/reach, 0, 1));
    }

    public static boolean landed(double drop, int divingTicks, boolean grounded) {
        return grounded && divingTicks > 0 && divingTicks <= PLUNGE_TIMEOUT && drop >= MIN_DROP;
    }
}
