package dev.ellderly.venom.client.render;

import dev.ellderly.venom.core.CombatProfile;

/** Render clock driven by server windup/contact events, never by a speculative input or hit. */
public final class CombatBeat {
    public enum Stage {
        NONE(0), SWEEP_CHARGE(14), SWEEP_FOLLOW(CombatProfile.SWEEP_RECOVERY),
        PLUNGE_CHARGE(13), PLUNGE_FALL(CombatProfile.PLUNGE_TIMEOUT + 4), PLUNGE_LAND(CombatProfile.PLUNGE_RECOVERY);
        final int life;
        Stage(int life) { this.life = life; }
    }

    private Stage stage = Stage.NONE;
    private int age;

    public Stage stage() { return stage; }
    public void start(Stage next) { stage = next; age = 0; }
    public void tick() { if (stage != Stage.NONE && ++age >= stage.life) start(Stage.NONE); }
    public float time(float partial) { return age + Math.clamp(partial, 0f, 1f); }

    /** Pose weights fade out or hold until the server's next event arrives. */
    public float weight(float pt) {
        float t = time(pt);
        return switch (stage) {
            case NONE -> 0;
            case SWEEP_CHARGE -> ease(t / CombatProfile.SWEEP_WINDUP) * ease((stage.life - t) / 4f);
            case SWEEP_FOLLOW, PLUNGE_LAND -> 1 - ease(t / stage.life);
            case PLUNGE_CHARGE -> ease(t / CombatProfile.PLUNGE_WINDUP) * ease((stage.life - t) / 4f);
            case PLUNGE_FALL -> ease((stage.life - t) / 5f);
        };
    }

    /** Cracks the tendril across the cone during the first half of the follow-through. */
    public float arc(float pt) { return -1 + 2 * ease(time(pt)/5); }
    public float tendril(float pt) {
        if (stage != Stage.SWEEP_FOLLOW) return 0;
        float t = time(pt);
        return ease(t / 1.35f) * ease((7 - t) / 3f);
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x*x*(3 - 2*x);
    }
}
