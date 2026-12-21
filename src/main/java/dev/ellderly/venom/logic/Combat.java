package dev.ellderly.venom.logic;

import dev.ellderly.venom.core.CombatProfile;
import dev.ellderly.venom.core.ModRegistry;
import dev.ellderly.venom.core.MoveState;
import dev.ellderly.venom.core.SymbioteData;
import dev.ellderly.venom.core.SymbioteForm;
import dev.ellderly.venom.network.Net;
import java.util.Comparator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Authoritative hit windows. Requests name a move, never a target, direction, speed, or hit position. */
public final class Combat {
    private Combat() {}
    private enum Phase { SWEEP, WINDUP, DIVE, RECOVERY }
    private static final class Action {
        final boolean plunge;
        final CombatProfile profile;
        final SymbioteForm form;
        final ServerLevel level;
        final Vec3 start;
        final Vec3 forward;
        int age;
        Phase phase;
        Action(ServerPlayer p, boolean plunge, SymbioteForm form, CombatProfile profile) {
            this.plunge = plunge;
            this.profile = profile;
            this.form = form;
            level = (ServerLevel) p.level();
            start = p.position();
            forward = Vec3.directionFromRotation(0, p.getYRot());
            phase = plunge ? Phase.WINDUP : Phase.SWEEP;
        }
    }

    private static final Map<ServerPlayer, Action> ACTIONS = new WeakHashMap<>();

    static boolean active(ServerPlayer p) { return ACTIONS.containsKey(p); }

    private static boolean usable(ServerPlayer p, SymbioteData d) {
        return d.activeForm().atLeast(SymbioteForm.SUIT) && d.weakened <= 0 && !d.isTransforming()
                && p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping()
                && !p.getAbilities().flying && !p.isFallFlying() && !p.isNoGravity()
                && !p.isInWater() && !p.isInLava() && SymbioteLogic.move(p).mode() == MoveState.NONE;
    }

    static void start(ServerPlayer p, SymbioteData d, boolean plunge) {
        if (active(p) || !usable(p, d) || (plunge ? p.onGround() : !p.onGround())) return;
        if (plunge) {
            // A jump on the floor or a tiny step down should never consume the resource.
            Vec3 at = p.position();
            if (p.level().clip(new ClipContext(at, at.add(0, -CombatProfile.MIN_DROP - .35, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) return;
        }
        boolean full = d.activeForm() == SymbioteForm.VENOM;
        CombatProfile profile = plunge ? CombatProfile.plunge(full) : CombatProfile.sweep(full);
        if (!profile.ready(p.isCreative(), d.biomass, plunge ? d.plungeCooldown : d.sweepCooldown)) return;
        if (plunge) d.plungeCooldown = profile.cooldown();
        else d.sweepCooldown = profile.cooldown();
        if (!p.isCreative()) d.biomass -= profile.biomass();
        Action action = new Action(p, plunge, d.activeForm(), profile);
        ACTIONS.put(p, action);
        SymbioteLogic.sound(p, ModRegistry.SND_GROWL, .72F, plunge ? .8F : 1.18F);
        Net.fx(p, plunge ? Net.Fx.PLUNGE_WINDUP : Net.Fx.SWEEP_WINDUP, action.forward);
        SymbioteLogic.sync(p);
    }

    static boolean intentionalPlunge(ServerPlayer p) {
        Action action = ACTIONS.get(p);
        return action != null && action.phase == Phase.DIVE && action.level == p.level() && usable(p, SymbioteLogic.data(p));
    }

    static void tick(ServerPlayer p) {
        Action a = ACTIONS.get(p);
        if (a == null) return;
        ++a.age;
        if (a.phase == Phase.RECOVERY) {
            if (a.age >= (a.plunge ? CombatProfile.PLUNGE_RECOVERY : CombatProfile.SWEEP_RECOVERY)) ACTIONS.remove(p);
            return;
        }
        SymbioteData d = SymbioteLogic.data(p);
        if (!usable(p, d) || d.activeForm() != a.form || a.level != p.level()
                || p.position().subtract(a.start).horizontalDistanceSqr() > 64 || Math.abs(p.getY() - a.start.y) > 70) {
            cancel(p);
            return;
        }
        switch (a.phase) {
            case SWEEP -> {
                if (!p.onGround()) cancel(p);
                else if (a.age >= CombatProfile.SWEEP_WINDUP) {
                    strike(p, a, false);
                    SymbioteLogic.sound(p, ModRegistry.SND_TENDRIL_SHOOT, 1.15F, .82F);
                    Net.fx(p, Net.Fx.SWEEP_HIT, a.forward);
                    recover(a);
                }
            }
            case WINDUP -> {
                if (p.onGround()) cancel(p);
                else if (a.age >= CombatProfile.PLUNGE_WINDUP) {
                    // One velocity change, so ordinary collisions and falling remain in charge thereafter.
                    Vec3 v = p.getDeltaMovement();
                    p.setDeltaMovement(v.x * .28, Math.min(-1.35, Math.max(-2.0, v.y)), v.z * .28);
                    p.hurtMarked = true;
                    p.hasImpulse = true;
                    a.phase = Phase.DIVE;
                    a.age = 0;
                    Net.fx(p, Net.Fx.PLUNGE_DROP, p.position());
                }
            }
            case DIVE -> {
                if (p.onGround()) {
                    if (!CombatProfile.landed(a.start.y - p.getY(), a.age, true)
                            || p.level().getBlockState(p.getOnPos()).getCollisionShape(p.level(), p.getOnPos()).isEmpty()) {
                        cancel(p);
                        return;
                    }
                    strike(p, a, true);
                    a.level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + .13, p.getZ(), 18, .85, .04, .85, .12);
                    SymbioteLogic.sound(p, ModRegistry.SND_SLAM, 1.85F, .74F);
                    Net.fx(p, Net.Fx.PLUNGE_HIT, p.position());
                    recover(a);
                } else if (a.age >= CombatProfile.PLUNGE_TIMEOUT) cancel(p);
            }
            case RECOVERY -> {}
        }
    }

    private static void cancel(ServerPlayer p) {
        ACTIONS.remove(p);
        Net.fx(p, Net.Fx.COMBAT_CANCEL, Vec3.ZERO);
    }

    private static void recover(Action a) {
        a.phase = Phase.RECOVERY;
        a.age = 0;
    }

    private static boolean vulnerable(ServerPlayer attacker, LivingEntity e) {
        if (e == attacker || !e.isAlive() || e.isSpectator() || e.isInvulnerable() || attacker.isAlliedTo(e)) return false;
        if (e instanceof OwnableEntity own && attacker.getUUID().equals(own.getOwnerUUID())) return false;
        if (e instanceof Player target) return attacker.canHarmPlayer(target);
        return true;
    }

    private static void strike(ServerPlayer p, Action a, boolean plunge) {
        CombatProfile profile = a.profile;
        Vec3 feet = p.position();
        Vec3 chest = feet.add(0, .58 * p.getBbHeight(), 0);
        Vec3 source = plunge ? feet.add(0, .32, 0) : chest;
        // Nearest useful targets first. Avoid unbounded raycasts in entity farms.
        var candidates = p.level().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(profile.reach(), 2, profile.reach()), e -> vulnerable(p, e));
        candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(feet)));
        int tested = 0, hits = 0;
        for (LivingEntity target : candidates) {
            Vec3 center = target.position().add(0, target.getBbHeight() * .53, 0);
            Vec3 off = center.subtract(plunge ? feet.add(0, .85, 0) : chest);
            if (!(plunge ? profile.inPlunge(off.x, off.y, off.z)
                    : profile.inSweep(off.x, off.y, off.z, a.forward.x, a.forward.z))) continue;
            if (++tested > 28) break;
            if (p.level().clip(new ClipContext(source, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType()
                    != HitResult.Type.MISS) continue;
            float damage = plunge ? profile.plungeDamage(off.horizontalDistance()) : profile.damage();
            if (target.hurt(p.damageSources().playerAttack(p), damage)) {
                target.knockback(profile.push(), -off.x, -off.z);
                if (plunge && off.horizontalDistanceSqr() > .04) {
                    target.setDeltaMovement(target.getDeltaMovement().add(0, .23, 0));
                    target.hurtMarked = true;
                    target.hasImpulse = true;
                }
                a.level.sendParticles(ModRegistry.STRAND.get(), center.x, center.y, center.z, 5, .18, .18, .18, .09);
                if (++hits >= (plunge ? 10 : 8)) break;
            }
        }
    }
}
