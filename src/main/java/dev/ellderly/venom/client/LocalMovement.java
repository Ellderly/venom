package dev.ellderly.venom.client;

import dev.ellderly.venom.core.ModRegistry;
import dev.ellderly.venom.core.MoveState;
import dev.ellderly.venom.core.SurfaceMath;
import dev.ellderly.venom.core.SwingPhysics;
import dev.ellderly.venom.core.SymbioteData;
import dev.ellderly.venom.core.SymbioteForm;
import dev.ellderly.venom.network.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client-side simulation of everything the symbiote adds to the way its host moves. Like all player movement in
 * Minecraft it runs on the owning client; the resulting {@link MoveState} is reported to the server.
 */
public final class LocalMovement {
    private LocalMovement() {}

    /** The local player's authoritative special-movement state. */
    public static MoveState state = MoveState.IDLE;
    /** Auto-cling to walls when touching them in mid-air. */
    public static boolean crawlMode = true;
    /** Low-drag flight after a leap / tendril release, so momentum carries like it should. */
    public static boolean ballistic;
    /** 0..1 charge of the super leap (shown on the HUD). */
    public static float leapCharge;
    public static double ropeLength;
    public static int stateTicks;

    /** Sneak has to be held this long before a jump turns into a leap, so ordinary sneaking stays ordinary. */
    private static final int LEAP_MIN = 10;
    private static int reattachCooldown;
    private static Vec3 clingVel = Vec3.ZERO;
    private static boolean nextRight = true;
    private static int chargeTicks;
    private static float pendingLeap = -1.0F;
    private static boolean jumpWasDown, sneakWasDown, swingWasDown;
    private static int airTicks;

    public static void reset() {
        state = MoveState.IDLE;
        ballistic = false;
        leapCharge = 0;
        chargeTicks = 0;
        pendingLeap = -1;
        clingVel = Vec3.ZERO;
        ropeLength = 0;
        swingInputTicks = obstructedChecks = 0;
        swingBlock = null;
        swingLevel = null;
        jumpWasDown = sneakWasDown = swingWasDown = false;
        reattachCooldown = stateTicks = airTicks = 0;
    }

    private static void setState(LocalPlayer p, MoveState next) {
        if (next.equals(state)) return;
        boolean modeChanged = next.mode() != state.mode();
        state = next;
        if (!next.swinging()) {
            swingBlock = null;
            swingLevel = null;
            obstructedChecks = 0;
        }
        if (modeChanged) stateTicks = 0;
        // small hitbox while gliding; SPIN_ATTACK has the elytra dimensions without vanilla's crawl visuals
        p.setForcedPose(next.gliding() ? Pose.SPIN_ATTACK : null);
        PacketDistributor.sendToServer(new Net.MoveUpdate(next));
    }

    private static Vec3 chest(Player p) {
        return p.position().add(0, p.getBbHeight() * 0.62, 0);
    }

    // ------------------------------------------------------------------------------------------------ per-tick input

    /** Runs before the player ticks: reads input and decides state changes. */
    public static void preTick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) {
            reset();
            return;
        }
        SymbioteData d = p.getData(ModRegistry.SYMBIOTE);
        SymbioteForm form = d.activeForm();
        boolean free = mc.screen == null;
        boolean jump = mc.options.keyJump.isDown() && free;
        boolean sneak = mc.options.keyShift.isDown() && free;
        boolean swingKey = Keys.SWING.isDown() && free;
        boolean jumpPressed = jump && !jumpWasDown;
        boolean sneakPressed = sneak && !sneakWasDown;
        boolean swingPressed = swingKey && !swingWasDown;
        jumpWasDown = jump;
        sneakWasDown = sneak;
        swingWasDown = swingKey;
        if (reattachCooldown > 0) reattachCooldown--;
        stateTicks++;
        airTicks = p.onGround() ? 0 : airTicks + 1;

        boolean blocked = !p.isAlive() || p.isSpectator() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying()
                || p.isSleeping() || !d.bonded;
        if (blocked || p.isInWater() || p.isInLava()) {
            if (state.mode() != MoveState.NONE) setState(p, MoveState.IDLE);
            ballistic = false;
            leapCharge = 0;
            chargeTicks = 0;
            swingInputTicks = 0;
            if (blocked) return;
        }
        boolean wet = p.isInWater() || p.isInLava();

        // ---- tendril swing ----
        if (state.swinging()) {
            if (!swingKey || !form.canSwing() || !anchorStillUsable(p, form)) releaseSwing(p);
        } else if (swingKey && form.canSwing() && !wet) {
            // Give a near miss a short window to catch a roofline; never raycast continuously while R is held.
            if (swingPressed) swingInputTicks = 6;
            if (swingInputTicks > 0 && --swingInputTicks % 5 == 0) {
                if (tryStartSwing(p, form)) swingInputTicks = 0;
            }
        } else {
            swingInputTicks = 0;
        }

        switch (state.mode()) {
            case MoveState.CLING -> {
                if (!form.canCrawl() || !crawlMode) {
                    detach(p, Vec3.ZERO, 6);
                } else if (jumpPressed && stateTicks > 3) {
                    Vec3 n = SurfaceMath.normal(state.normal());
                    Vec3 look = p.getLookAngle();
                    double power = 0.55 + 0.12 * form.ordinal();
                    Vec3 v = n.scale(0.42).add(look.scale(power)).add(0, 0.36, 0);
                    detach(p, v, 9);
                    ballistic = true;
                    PacketDistributor.sendToServer(new Net.UseAbility(Net.UseAbility.LEAP));
                } else if (sneakPressed) {
                    detach(p, SurfaceMath.normal(state.normal()).scale(0.12), 12);
                }
            }
            case MoveState.GLIDE -> {
                if (!form.canGlide() || p.onGround() || jumpPressed || sneakPressed) {
                    setState(p, MoveState.IDLE);
                    ballistic = !p.onGround();
                } else if (p.horizontalCollision && crawlMode && form.canCrawl() && stateTicks > 5) {
                    Direction wall = findWall(p);
                    if (wall != null) attach(p, wall.getOpposite());
                    else setState(p, MoveState.IDLE);
                }
            }
            case MoveState.NONE -> {
                if (wet) break;
                boolean canAttach = form.canCrawl() && crawlMode && reattachCooldown == 0 && !p.onGround();
                if (canAttach && p.horizontalCollision) {
                    Direction wall = findWall(p);
                    if (wall != null) attach(p, wall.getOpposite());
                } else if (canAttach && jump && p.verticalCollision && !p.verticalCollisionBelow) {
                    attach(p, Direction.DOWN);
                } else if (form.canGlide() && jumpPressed && !p.onGround() && airTicks > 4) {
                    setState(p, MoveState.glide());
                    ballistic = false;
                }
            }
            default -> {}
        }

        // ---- super leap: hold sneak on the ground to coil up, jump to release ----
        if (state.mode() == MoveState.NONE && form.atLeast(SymbioteForm.EMPOWERED) && p.onGround() && sneak) {
            chargeTicks++;
            leapCharge = Mth.clamp((chargeTicks - LEAP_MIN) / 22.0F, 0.0F, 1.0F);
            if (jumpPressed && chargeTicks >= LEAP_MIN) {
                pendingLeap = leapCharge;
                chargeTicks = 0;
                leapCharge = 0;
            }
        } else {
            chargeTicks = 0;
            leapCharge = 0;
        }

        if (ballistic && (p.onGround() || wet)) ballistic = false;
    }

    /** Runs after the player ticked. */
    public static void postTick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) return;
        if (pendingLeap >= 0.0F) {
            SymbioteForm form = p.getData(ModRegistry.SYMBIOTE).activeForm();
            float c = pendingLeap;
            pendingLeap = -1.0F;
            double factor = switch (form) {
                case EMPOWERED -> 0.8;
                case SUIT -> 1.0;
                case VENOM -> 1.15;
                default -> 0.0;
            };
            if (factor > 0) {
                Vec3 look = p.getLookAngle();
                Vec3 dir = new Vec3(look.x, Math.max(look.y, 0.3), look.z).normalize();
                double power = (0.8 + 1.15 * c) * factor;
                Vec3 v = dir.scale(power);
                v = new Vec3(v.x, Math.max(v.y, 0.5 + 0.45 * c), v.z);
                p.setDeltaMovement(v);
                p.hasImpulse = true;
                ballistic = true;
                PacketDistributor.sendToServer(new Net.UseAbility(Net.UseAbility.LEAP));
            }
        }
    }

    public static void toggleCrawl(Minecraft mc) {
        crawlMode = !crawlMode;
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable(crawlMode ? "message.venom.crawl_on" : "message.venom.crawl_off"), true);
        }
    }

    // ------------------------------------------------------------------------------------------------ cling

    private static Direction cornerFrom;
    private static Vec3 cornerPos = Vec3.ZERO;

    private static void attach(LocalPlayer p, Direction normal) {
        clingVel = Vec3.ZERO;
        cornerFrom = null;
        ballistic = false;
        p.setSprinting(false);
        setState(p, MoveState.cling(normal));
    }

    private static void detach(LocalPlayer p, Vec3 velocity, int cooldown) {
        reattachCooldown = cooldown;
        setState(p, MoveState.IDLE);
        p.setDeltaMovement(velocity);
        clingVel = Vec3.ZERO;
    }

    /** Which horizontal direction has a wall we are pressing against (pointing at the wall). */
    private static Direction findWall(LocalPlayer p) {
        Level level = p.level();
        AABB bb = p.getBoundingBox();
        Vec3 want = p.getDeltaMovement().multiply(1, 0, 1);
        Vec3 look = p.getLookAngle().multiply(1, 0, 1);
        Vec3 input = SurfaceMath.forwardOf(p.getYRot()).scale(p.zza).add(SurfaceMath.rightOf(p.getYRot()).scale(-p.xxa));
        Direction best = null;
        double bestScore = 0.05;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            Vec3 v = SurfaceMath.normal(dir);
            // only the upper body counts: hopping up a one-block step must never glue you to it
            AABB upper = new AABB(bb.minX, bb.minY + bb.getYsize() * 0.55, bb.minZ, bb.maxX, bb.maxY - 0.05, bb.maxZ);
            if (level.noCollision(p, upper.move(v.scale(0.1)))) continue;
            double score = v.dot(input) * 1.5 + v.dot(want) * 4.0 + v.dot(look) * 0.6;
            if (score > bestScore) {
                bestScore = score;
                best = dir;
            }
        }
        return best;
    }

    private static Direction dominant(Vec3 v) {
        return Direction.getNearest(v.x, v.y, v.z);
    }

    private static boolean clingTravel(LocalPlayer p, Vec3 input) {
        SymbioteForm form = p.getData(ModRegistry.SYMBIOTE).activeForm();
        Level level = p.level();
        Direction nd = state.normal();
        Vec3 n = SurfaceMath.normal(nd);
        Vec3 look = p.getLookAngle();
        Vec3 f = SurfaceMath.heading(look, nd, p.getYRot());
        Vec3 r = f.cross(n);
        if (r.dot(SurfaceMath.rightOf(p.getYRot())) < 0) r = r.scale(-1);

        double speed = form.crawlSpeed() * (Minecraft.getInstance().options.keySprint.isDown() ? 1.45 : 1.0);
        Vec3 want = f.scale(input.z).add(r.scale(-input.x));
        double len = want.length();
        if (len > 1.0E-4) want = want.scale(Math.min(1.0, len) / len * speed);
        clingVel = clingVel.lerp(want, 0.45);
        if (clingVel.lengthSqr() < 1.0E-5) clingVel = Vec3.ZERO;

        Vec3 before = p.position();
        Vec3 mv = clingVel.add(n.scale(-0.08));
        p.setDeltaMovement(mv);
        p.move(MoverType.SELF, mv);
        Vec3 moved = p.position().subtract(before);
        p.resetFallDistance();
        p.setSprinting(false);
        p.calculateEntityAnimation(false);

        double sp = clingVel.length();
        Direction dir = sp > 0.02 ? dominant(clingVel) : null;
        boolean attached = !level.noCollision(p, p.getBoundingBox().move(n.scale(-0.12)));
        if (!attached) {
            // crawled past an outer edge: wrap around it onto the neighbouring face
            if (dir != null && dir.getAxis() != nd.getAxis()) {
                Vec3 dv = SurfaceMath.normal(dir);
                AABB probe = p.getBoundingBox().move(n.scale(-0.32)).move(dv.scale(-0.14));
                if (!level.noCollision(p, probe)) {
                    p.move(MoverType.SELF, n.scale(-0.32));
                    p.move(MoverType.SELF, dv.scale(-0.3));
                    if (dir == Direction.UP) {
                        // pulled ourselves over the top of the wall
                        reattachCooldown = 6;
                        setState(p, MoveState.IDLE);
                        p.setDeltaMovement(clingVel.scale(0.5));
                    } else {
                        clingVel = Vec3.ZERO;
                        setState(p, MoveState.cling(dir));
                        p.setDeltaMovement(Vec3.ZERO);
                    }
                    return true;
                }
            }
            reattachCooldown = 4;
            setState(p, MoveState.IDLE);
            p.setDeltaMovement(clingVel);
            return true;
        }
        if (dir != null && dir.getAxis() != nd.getAxis()) {
            // ran into an inner corner: step onto the surface in front of us
            Vec3 dv = SurfaceMath.normal(dir);
            double intended = mv.dot(dv);
            if (intended > 0.02 && moved.dot(dv) < intended * 0.3) {
                Direction next = dir.getOpposite();
                clingVel = Vec3.ZERO;
                // pushing into a corner must not flip-flop between its two faces every tick
                if (next == cornerFrom && p.position().distanceToSqr(cornerPos) < 0.5 * 0.5) {
                    p.setDeltaMovement(Vec3.ZERO);
                    return true;
                }
                cornerFrom = nd;
                cornerPos = p.position();
                if (next == Direction.UP) {
                    setState(p, MoveState.IDLE);  // reached the floor
                } else {
                    setState(p, MoveState.cling(next));
                }
                p.setDeltaMovement(Vec3.ZERO);
                return true;
            }
        }
        p.setDeltaMovement(clingVel);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ swing

    private static BlockPos swingBlock;
    private static Level swingLevel;
    private static int swingInputTicks, obstructedChecks;
    // Direct aim wins. Fallbacks search above and just to either side for a visible building edge.
    private static final float[] AIM_LIFT = {0, 8, 17, 27, 40, 12, 12, 27, 27};
    private static final float[] AIM_YAW =  {0, 0,  0,  0,  0, -8,  8, -8,  8};

    private static boolean anchorStillUsable(LocalPlayer p, SymbioteForm form) {
        if (swingLevel != p.level() || swingBlock == null || !p.level().hasChunkAt(swingBlock)
                || p.level().getBlockState(swingBlock).getCollisionShape(p.level(), swingBlock).isEmpty()
                || chest(p).distanceToSqr(state.anchor()) > Mth.square(form.tendrilRange() + 4.0)) return false;
        if (stateTicks % 4 == 0) {
            Vec3 c = chest(p);
            BlockHitResult hit = p.level().clip(new ClipContext(c, state.anchor(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            boolean blocked = hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(swingBlock)
                    && hit.getLocation().distanceToSqr(state.anchor()) > 0.25;
            obstructedChecks = blocked ? obstructedChecks + 1 : 0;
        }
        // Briefly brushing a corner is fine; don't keep swinging through a wall.
        return obstructedChecks < 2;
    }

    private static boolean tryStartSwing(LocalPlayer p, SymbioteForm form) {
        double range = form.tendrilRange();
        Vec3 eye = p.getEyePosition();
        BlockHitResult found = null;
        for (int i = 0; i < AIM_LIFT.length; ++i) {
            Vec3 dir = Vec3.directionFromRotation(Mth.clamp(p.getXRot() - AIM_LIFT[i], -89.0F, 89.0F), p.getYRot() + AIM_YAW[i]);
            BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(dir.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (hit.getType() == HitResult.Type.BLOCK && (i == 0 || hit.getLocation().y > p.getY() + 2.0)) {
                found = hit;
                break;
            }
        }
        if (found == null) {
            if (swingInputTicks == 5) ClientAnim.get(p).lash(eye.add(p.getLookAngle().scale(Math.min(range, 18.0))), nextRight);
            return false;
        }
        Vec3 c = chest(p), anchor = found.getLocation();
        swingBlock = found.getBlockPos().immutable();
        swingLevel = p.level();
        obstructedChecks = 0;
        ropeLength = Math.clamp(c.distanceTo(anchor), SwingPhysics.MIN_LENGTH, range);
        if (p.onGround() && anchor.y - c.y > 2.0) {
            // A small, single takeoff for a high anchor; never stack extra speed on an airborne catch.
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, Math.max(0.36, v.y), v.z);
        }
        ballistic = false;
        setState(p, MoveState.swing(anchor, nextRight));
        nextRight = !nextRight;
        return true;
    }

    private static void releaseSwing(LocalPlayer p) {
        if (!p.onGround()) {
            Vec3 v = p.getDeltaMovement();
            var carry = SwingPhysics.limited(v.x, v.y, v.z);
            p.setDeltaMovement(carry.x(), carry.y(), carry.z());
            ballistic = true;
        }
        reattachCooldown = 5;
        swingInputTicks = 0;
        setState(p, MoveState.IDLE);
    }

    /** Discard prediction only for the rejected anchor, not a newer swing. Never echo a rejection back. */
    public static void rejectSwing(LocalPlayer p, Vec3 rejected) {
        if (!state.swinging() || !state.anchor().equals(rejected)) return;
        state = MoveState.IDLE;
        swingBlock = null;
        swingLevel = null;
        swingInputTicks = obstructedChecks = stateTicks = 0;
        reattachCooldown = 5;
        ballistic = false;
        p.setForcedPose(null);
    }

    private static Vec3 steer(LocalPlayer p, Vec3 input, double accel) {
        return SurfaceMath.forwardOf(p.getYRot()).scale(input.z * accel).add(SurfaceMath.rightOf(p.getYRot()).scale(-input.x * accel));
    }

    private static boolean swingTravel(LocalPlayer p, Vec3 input) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 anchor = state.anchor();
        Vec3 c = chest(p);
        double range = p.getData(ModRegistry.SYMBIOTE).activeForm().tendrilRange();
        ropeLength = SwingPhysics.reel(ropeLength, range, mc.options.keyJump.isDown(), mc.options.keyShift.isDown());
        if (p.onGround() && c.distanceTo(anchor) < ropeLength - 0.3) return false;

        Vec3 wish = steer(p, input, 1.0);
        Vec3 v = p.getDeltaMovement();
        var next = SwingPhysics.step(c.x - anchor.x, c.y - anchor.y, c.z - anchor.z, v.x, v.y, v.z,
                ropeLength, wish.x, wish.z, p.getGravity());
        Vec3 move = new Vec3(next.x(), next.y(), next.z());
        Vec3 before = p.position();
        p.setDeltaMovement(move);
        p.move(MoverType.SELF, move);
        if (p.horizontalCollision || p.verticalCollision) {
            // Keep velocity along a wall. Never store the blocked component as launch energy.
            Vec3 moved = p.position().subtract(before);
            p.setDeltaMovement(Math.abs(move.x - moved.x) > 1.0e-5 ? 0 : move.x,
                    Math.abs(move.y - moved.y) > 1.0e-5 ? 0 : move.y,
                    Math.abs(move.z - moved.z) > 1.0e-5 ? 0 : move.z);
        }
        p.resetFallDistance();
        p.calculateEntityAnimation(false);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ glide / ballistic

    private static boolean glideTravel(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        Vec3 look = p.getLookAngle();
        float pitch = p.getXRot() * Mth.DEG_TO_RAD;
        double hLook = Math.sqrt(look.x * look.x + look.z * look.z);
        double hSpeed = v.horizontalDistance();
        double g = p.getGravity();
        double lift = Mth.square(Math.cos(pitch));
        v = v.add(0, g * (-1.0 + lift * 0.75), 0);
        if (v.y < 0 && hLook > 0) {
            double d = v.y * -0.1 * lift;
            v = v.add(look.x * d / hLook, d, look.z * d / hLook);
        }
        if (pitch < 0 && hLook > 0) {
            double d = hSpeed * -Mth.sin(pitch) * 0.04;
            v = v.add(-look.x * d / hLook, d * 3.2, -look.z * d / hLook);
        }
        if (hLook > 0) v = v.add((look.x / hLook * hSpeed - v.x) * 0.1, 0, (look.z / hLook * hSpeed - v.z) * 0.1);
        v = v.multiply(0.99, 0.98, 0.99);
        p.setDeltaMovement(v);
        p.move(MoverType.SELF, v);
        p.resetFallDistance();
        p.calculateEntityAnimation(false);
        return true;
    }

    private static boolean ballisticTravel(LocalPlayer p, Vec3 input) {
        Vec3 v = p.getDeltaMovement();
        if (p.onGround() || v.horizontalDistanceSqr() < 0.25 * 0.25) {
            ballistic = false;
            return false;
        }
        v = v.add(0, -p.getGravity(), 0).add(steer(p, input, 0.022));
        v = v.multiply(0.985, 0.985, 0.985);
        p.setDeltaMovement(v);
        p.move(MoverType.SELF, v);
        p.calculateEntityAnimation(false);
        if (p.horizontalCollision) ballistic = false;
        return true;
    }

    /** Called from the {@code Player.travel} mixin for the local player. */
    public static boolean travel(Player player, Vec3 input) {
        if (!(player instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return false;
        if (p.getAbilities().flying || p.isPassenger() || p.isInWater() || p.isInLava()) return false;
        return switch (state.mode()) {
            case MoveState.CLING -> clingTravel(p, input);
            case MoveState.SWING -> swingTravel(p, input);
            case MoveState.GLIDE -> glideTravel(p);
            default -> ballistic && ballisticTravel(p, input);
        };
    }
}
