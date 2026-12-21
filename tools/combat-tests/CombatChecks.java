import dev.ellderly.venom.core.CombatProfile;
import dev.ellderly.venom.client.render.CombatBeat;
import dev.ellderly.venom.client.render.CombatBeat.Stage;
import java.util.Random;

public final class CombatChecks {
    private static int checks;
    private static void check(boolean pass, String why) {
        if (!pass) throw new AssertionError(why);
        ++checks;
    }
    public static void main(String[] args) {
        CombatProfile suit = CombatProfile.sweep(false), full = CombatProfile.sweep(true);
        CombatProfile lightDive = CombatProfile.plunge(false), dive = CombatProfile.plunge(true);
        check(full.reach() > suit.reach() && full.damage() > suit.damage() && full.biomass() > suit.biomass(), "full crescent hits harder for more biomass");
        check(dive.reach() > lightDive.reach() && dive.cooldown() < lightDive.cooldown(), "full plunge is wider and recovers faster");
        check(!full.ready(false, .4f, 0) && !full.ready(true, 100, 1), "reserve and cooldown gates");
        check(full.ready(false, full.biomass(), 0) && full.ready(true, 0, 0), "exact reserve and creative bypass");
        check(!full.ready(false, Float.NaN, 0), "invalid reserve is not valid fuel");
        check(full.inSweep(0, 0, 5, 0, 1) && !full.inSweep(0, 0, -5, 0, 1), "front/rear");
        check(!full.inSweep(0, 1.61, 2, 0, 1) && !full.inSweep(0, 0, 5.41, 0, 1), "sweep height/range");
        check(full.inSweep(4, 0, 3, 0, 1) && !full.inSweep(4, 0, 1, 0, 1), "sweep cone edges");
        check(dive.inPlunge(3, 1.5, 2) && !lightDive.inPlunge(3, 1.5, 2) && !dive.inPlunge(3, 1.56, 2), "plunge radius and vertical limits");
        check(dive.plungeDamage(0) == dive.damage() && dive.plungeDamage(dive.reach()) < dive.damage(), "impact falloff");
        check(CombatProfile.landed(2.01, 1, true) && !CombatProfile.landed(1.99, 1, true)
                && !CombatProfile.landed(9, 1, false) && !CombatProfile.landed(9, 37, true), "only a timed ground contact after a real drop");
        Random rnd = new Random(71);
        for (int i = 0; i < 10000; i++) {
            double yaw = rnd.nextDouble() * Math.TAU, phi = rnd.nextDouble() * Math.TAU;
            double r = rnd.nextDouble() * 7, y = rnd.nextDouble(-3, 3);
            double ax = r*Math.sin(phi), az = r*Math.cos(phi);
            double bx = r*Math.sin(phi+yaw), bz = r*Math.cos(phi+yaw);
            if (full.inSweep(ax, y, az, 0, 1) != full.inSweep(bx, y, bz, Math.sin(yaw), Math.cos(yaw)))
                throw new AssertionError("sweep footprint depends on world heading");
            float d = dive.plungeDamage(r);
            if (!(d <= dive.damage() && d >= .54*dive.damage())) throw new AssertionError("falloff overshoots");
        }
        check(true, "10,000 deterministic world headings and damage falloff samples");

        CombatBeat beat = new CombatBeat();
        beat.start(Stage.SWEEP_CHARGE);
        check(beat.weight(0) == 0 && beat.tendril(0) == 0, "wind-up does not show contact");
        for (int i = 0; i < CombatProfile.SWEEP_WINDUP; ++i) beat.tick();
        check(beat.weight(0) > .95, "visible wound-up stance");
        beat.start(Stage.SWEEP_FOLLOW);
        check(beat.arc(0) == -1 && beat.weight(0) == 1, "impact keys are server driven");
        for (int i = 0; i < 3; ++i) beat.tick();
        check(beat.tendril(.35f) > .95 && beat.arc(.35f) > 0, "full sweeping tendril extends during follow-through");
        for (int i = 0; i < 10; ++i) beat.tick();
        check(beat.stage() == Stage.NONE && beat.weight(0) == 0 && beat.tendril(0) == 0, "recovery goes idle");
        beat.start(Stage.PLUNGE_CHARGE);
        for (int i = 0; i < CombatProfile.PLUNGE_WINDUP; ++i) beat.tick();
        check(beat.weight(0) > .95 && beat.stage() == Stage.PLUNGE_CHARGE, "a missed FX cannot invent an impact");
        beat.start(Stage.PLUNGE_FALL);
        check(beat.weight(0) == 1 && beat.tendril(0) == 0, "plunge has a distinct silhouette");
        beat.start(Stage.PLUNGE_LAND);
        float initial = beat.weight(0);
        for (int i = 0; i < 5; ++i) beat.tick();
        check(initial > beat.weight(0) && beat.weight(0) > 0, "impact crouch untucks over time");
        beat.start(Stage.NONE);
        check(beat.weight(0) == 0, "cancel clears the pose");
        System.out.println("PASS: " + checks + " combat checks (including 10,000 sampled headings)");
    }
}
