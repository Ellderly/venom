package dev.ellderly.venom.client.render;

/**
 * Visual-only, tick-rate envelopes for web traversal. Driven by observed displacement for local
 * and remote players alike, without extra packets. Rendering interpolates adjacent samples.
 */
public final class TraversalBeat {
    public float drive, oldDrive, rise, oldRise, bank, oldBank;
    public float catchPose, oldCatch, release, oldRelease, impact, oldImpact;
    private boolean hadLine, wasGrounded, initialized;
    private float descent, releaseHand = 1F;

    public void tick(boolean bonded, boolean line, boolean right, boolean grounded, boolean special,
                     double dx, double dy, double dz, float yawDelta) {
        oldDrive = drive; oldRise = rise; oldBank = bank;
        oldCatch = catchPose; oldRelease = release; oldImpact = impact;
        if (!bonded || dx*dx+dy*dy+dz*dz > 36.0) {
            drive=oldDrive=rise=oldRise=bank=oldBank=0;
            catchPose=oldCatch=release=oldRelease=impact=oldImpact=descent=0;
            hadLine=false; initialized=false; return;
        }
        if (!initialized) { wasGrounded=grounded; hadLine=false; initialized=true; }
        boolean catchNow = line && (!hadLine || (right ? 1F : -1F) != releaseHand);
        if (line) releaseHand = right ? 1F : -1F;

        float speed = (float)Math.sqrt(dx*dx + dz*dz);
        drive = smooth(drive, line ? limit(speed/1.65F,0,1) : 0,.30F);
        rise = smooth(rise, line ? limit((float)dy/.95F,-1,1) : 0,.36F);
        bank = smooth(bank, line ? limit(yawDelta/16F,-1,1) : 0,.25F);
        catchPose = catchNow ? 1 : fade(catchPose,.18F);
        release = !line && hadLine && !grounded && !special ? 1
                : line || grounded || special ? 0 : fade(release,.095F);
        impact = grounded && !wasGrounded && !special ? limit((descent-.25F)/.9F,0,1)
                : fade(impact,.13F);
        if (grounded || special) descent=0;
        else descent = (float)Math.max(descent*.88, -dy);
        wasGrounded=grounded; hadLine=line;
    }

    public float releasedHand() { return releaseHand; }
    private static float smooth(float v, float dest, float f) {
        return Math.abs(dest-v) < .002F ? dest : v+(dest-v)*f;
    }
    private static float limit(float v, float min, float max) { return Math.max(min,Math.min(v,max)); }
    private static float fade(float v, float step) { return Math.max(0, v-step); }
}
