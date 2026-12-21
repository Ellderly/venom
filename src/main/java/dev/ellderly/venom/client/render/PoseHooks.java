package dev.ellderly.venom.client.render;

import dev.ellderly.venom.client.ClientAnim;
import dev.ellderly.venom.core.ModRegistry;
import dev.ellderly.venom.core.SymbioteData;
import dev.ellderly.venom.core.SymbioteForm;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Called from mixins: layers the symbiote's body language on top of the vanilla player animation. */
public final class PoseHooks {
    private PoseHooks() {}

    public static boolean hidesArmor(LivingEntity entity) {
        if (!(entity instanceof AbstractClientPlayer player)) return false;
        SymbioteData d = player.getData(ModRegistry.SYMBIOTE);
        return d.bonded && d.upper().atLeast(SymbioteForm.SUIT) && d.coverage(0.0F) > 0.45F;
    }

    private static void rot(ModelPart part, float w, float x, float y, float z) {
        part.xRot = Mth.rotLerp(w, part.xRot * Mth.RAD_TO_DEG, x * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        part.yRot = Mth.rotLerp(w, part.yRot * Mth.RAD_TO_DEG, y * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        part.zRot = Mth.rotLerp(w, part.zRot * Mth.RAD_TO_DEG, z * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }

    public static void pose(HumanoidModel<?> model, LivingEntity entity, float age) {
        if (age == 0.0F || !(entity instanceof AbstractClientPlayer player)) return; // age 0 = first-person arm pass
        SymbioteData d = player.getData(ModRegistry.SYMBIOTE);
        if (!d.bonded) return;
        ClientAnim a = ClientAnim.get(player);
        float pt = Mth.clamp(age - player.tickCount, 0.0F, 1.0F);

        float cling = Mth.lerp(pt, a.clingO, a.cling);
        if (cling > 0.001F) {
            float ph = Mth.lerp(pt, a.crawlPhaseO, a.crawlPhase);
            float s = Mth.sin(ph), c = Mth.cos(ph);
            rot(model.rightArm, cling, -2.35F + 0.5F * s, 0.0F, -0.5F - 0.1F * c);
            rot(model.leftArm, cling, -2.35F - 0.5F * s, 0.0F, 0.5F + 0.1F * c);
            rot(model.rightLeg, cling, -0.85F - 0.5F * s, 0.0F, 0.42F);
            rot(model.leftLeg, cling, -0.85F + 0.5F * s, 0.0F, -0.42F);
            model.rightLeg.z = Mth.lerp(cling, model.rightLeg.z, -0.5F);
            model.leftLeg.z = Mth.lerp(cling, model.leftLeg.z, -0.5F);
        }

        float glide = Mth.lerp(pt, a.glideO, a.glide);
        if (glide > 0.001F) {
            float flutter = 0.04F * Mth.sin(age * 0.9F);
            rot(model.rightArm, glide, 0.12F, 0.0F, 1.32F + flutter);
            rot(model.leftArm, glide, 0.12F, 0.0F, -1.32F - flutter);
            rot(model.rightLeg, glide, 0.1F, 0.0F, 0.26F);
            rot(model.leftLeg, glide, 0.1F, 0.0F, -0.26F);
        }

        float swing = Mth.lerp(pt, a.swingO, a.swing);
        TraversalBeat beat = a.traversal;
        if (swing > 0.001F) {
            float side = a.anchorRight ? 1F : -1F;
            float drive = Mth.lerp(pt, beat.oldDrive, beat.drive);
            float rise = Mth.lerp(pt, beat.oldRise, beat.rise);
            float load = Mth.lerp(pt, beat.oldCatch, beat.catchPose);
            float bank = Mth.lerp(pt, beat.oldBank, beat.bank);
            // Arm remains planted; on the catch the free shoulder reaches back, through the
            // low point the legs stream back, and on ascent the leading knee folds forward.
            pointArm(model, player, a.anchorRight, a.anchor, swing, pt);
            ModelPart freeArm = a.anchorRight ? model.leftArm : model.rightArm;
            ModelPart nearLeg = a.anchorRight ? model.rightLeg : model.leftLeg;
            ModelPart farLeg = a.anchorRight ? model.leftLeg : model.rightLeg;
            rot(freeArm, swing, .24F+.65F*drive-.52F*load, side*(.15F+.33F*load),
                    -side*(.34F+.34F*load)+bank*.16F);
            float tuck = Math.max(0, rise);
            rot(nearLeg, swing, -.42F-.72F*tuck+.32F*drive, side*.13F, side*.14F);
            rot(farLeg, swing, .25F+.65F*drive-.3F*tuck, -side*.09F, -side*.20F);
            model.body.xRot += swing*(.19F*drive-.22F*rise);
            model.body.yRot += swing*side*(.10F+.16F*load);
        }

        // Follow-through is separate from the shrinking rope; never overrides crawl or glide.
        float release = Mth.lerp(pt, beat.oldRelease, beat.release)*(1-swing)*(1-cling)*(1-glide);
        if (release > .001F) {
            float side = beat.releasedHand();
            rot(side > 0 ? model.rightArm : model.leftArm, release, -.85F, side*.35F, side*.85F);
            rot(side > 0 ? model.leftArm : model.rightArm, release, .65F, -side*.20F, -side*.64F);
            rot(side > 0 ? model.rightLeg : model.leftLeg, release, -.84F, .04F, side*.18F);
            rot(side > 0 ? model.leftLeg : model.rightLeg, release, .46F, -.04F, -side*.15F);
        }

        // Controlled recovery: lower shoulders and hips together rather than scaling the player.
        float land = Mth.lerp(pt, beat.oldImpact, beat.impact)*(1-swing)*(1-glide)*(1-cling);
        if (land > .001F) {
            float drop = 2.1F*land;
            model.body.y += drop; model.head.y += drop;
            model.leftArm.y += drop; model.rightArm.y += drop;
            model.body.xRot += .43F*land; model.head.xRot -= .18F*land;
            rot(model.rightLeg, land, -.52F, .1F, .18F);
            rot(model.leftLeg, land, -.27F, -.10F, -.19F);
            rot(model.rightArm, land, -.54F, .19F, .55F);
            rot(model.leftArm, land, -.72F, -.25F, -.69F);
        }

        float lash = a.lashExtension(pt);
        if (lash > 0.001F) pointArm(model, player, a.lashRight, a.lashTarget, Math.min(1.0F, lash * 1.6F), pt);

        float roar = Mth.lerp(pt, a.roarO, a.roar);
        if (roar > 0.001F) {
            float shake = 0.05F * Mth.sin(age * 2.4F);
            rot(model.rightArm, roar, 0.55F + shake, 0.0F, 0.75F);
            rot(model.leftArm, roar, 0.55F - shake, 0.0F, -0.75F);
            model.head.xRot -= 0.3F * roar;
            model.body.xRot -= 0.12F * roar;
        }

        if (a.leapTicks > 0 && cling < 0.5F && glide < 0.5F) {
            float w = Mth.clamp((a.leapTicks - pt) / 10.0F, 0.0F, 1.0F);
            rot(model.rightArm, w, 0.9F, 0.0F, 0.3F);
            rot(model.leftArm, w, 0.9F, 0.0F, -0.3F);
            rot(model.rightLeg, w, 0.5F, 0.0F, 0.05F);
            rot(model.leftLeg, w, -0.4F, 0.0F, -0.05F);
        }
        attack(model, a.combat, pt, (1-cling)*(1-glide)*(1-swing));
        model.hat.copyFrom(model.head);
    }

    private static void attack(HumanoidModel<?> model, CombatBeat beat, float pt, float blend) {
        float w = beat.weight(pt) * blend;
        if (w < 0.001F) return;
        switch (beat.stage()) {
            case SWEEP_CHARGE -> {
                model.body.yRot -= .69F*w;
                model.body.xRot += .22F*w;
                rot(model.rightArm, w, .29F, -1.18F, .73F);
                rot(model.leftArm, w, -1.19F, .24F, -.51F);
                rot(model.rightLeg, w, -.60F, -.17F, .15F);
                rot(model.leftLeg, w, .35F, .19F, -.14F);
                model.head.yRot += .26F*w;
            }
            case SWEEP_FOLLOW -> {
                float arc = beat.arc(pt);
                model.body.yRot += (.09F+arc*.82F)*w;
                model.body.xRot += .23F*w;
                rot(model.rightArm, w, -1.30F+.28F*arc, .15F+arc*1.15F, .60F);
                rot(model.leftArm, w, .54F, -.56F, -.74F);
                rot(model.rightLeg, w, .40F, .24F, .21F);
                rot(model.leftLeg, w, -.55F, .07F, -.27F);
                model.head.yRot -= .26F*arc*w;
            }
            case PLUNGE_CHARGE -> {
                model.body.xRot -= .25F*w;
                model.head.xRot += .32F*w;
                rot(model.rightArm, w, -2.56F, -.28F, .35F);
                rot(model.leftArm, w, -2.63F, .28F, -.35F);
                rot(model.rightLeg, w, -.69F, .08F, .19F);
                rot(model.leftLeg, w, -.78F, -.08F, -.25F);
            }
            case PLUNGE_FALL -> {
                model.body.xRot += .34F*w;
                rot(model.rightArm, w, -1.39F, -.32F, .29F);
                rot(model.leftArm, w, -1.43F, .32F, -.27F);
                rot(model.rightLeg, w, .30F, .06F, .04F);
                rot(model.leftLeg, w, .56F, -.06F, -.06F);
            }
            case PLUNGE_LAND -> {
                float drop = 2.5F*w;
                model.body.y += drop; model.head.y += drop;
                model.rightArm.y += drop; model.leftArm.y += drop;
                model.body.xRot += .61F*w;
                model.head.xRot -= .34F*w;
                rot(model.rightArm, w, -.56F, -.16F, .34F);
                rot(model.leftArm, w, -.73F, .16F, -.34F);
                rot(model.rightLeg, w, -.92F, .14F, .32F);
                rot(model.leftLeg, w, -.89F, -.14F, -.32F);
            }
            default -> {}
        }
    }

    /** Aims an arm at a world position (same convention vanilla uses for bows: yaw via yRot, elevation via xRot). */
    private static void pointArm(HumanoidModel<?> model, AbstractClientPlayer player, boolean right, Vec3 target, float w, float pt) {
        Vec3 shoulder = player.getPosition(pt).add(0, player.getBbHeight() * 0.75, 0);
        Vec3 dir = target.subtract(shoulder);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        float elevation = (float) Math.atan2(dir.y, horiz);
        float bodyYaw = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        float yawTo = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG);
        float rel = Mth.clamp(Mth.wrapDegrees(yawTo - bodyYaw), -100.0F, 100.0F) * Mth.DEG_TO_RAD;
        ModelPart arm = right ? model.rightArm : model.leftArm;
        rot(arm, w, -Mth.HALF_PI - elevation, rel, 0.0F);
    }
}
