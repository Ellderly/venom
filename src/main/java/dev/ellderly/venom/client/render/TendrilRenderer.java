package dev.ellderly.venom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ellderly.venom.VenomMod;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Draws the living web in a vanilla entity pass, also usable by Iris shader packs. */
public final class TendrilRenderer {
    private TendrilRenderer() {}
    public static final ResourceLocation TEXTURE = VenomMod.id("textures/entity/tendril.png");
    // Only accessed synchronously from AFTER_ENTITIES on the render thread.
    private static final TendrilMesh MESH = new TendrilMesh();

    public static void draw(PoseStack poseStack, MultiBufferSource buffers, Vec3 origin, Vec3 from, Vec3 to,
                            float extension, float slack, float time, float radius, int light) {
        if (!MESH.build((float)(from.x-origin.x), (float)(from.y-origin.y), (float)(from.z-origin.z),
                (float)(to.x-from.x), (float)(to.y-from.y), (float)(to.z-from.z),
                extension, slack, time, radius)) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        int sides = MESH.sides, ringSize = sides * TendrilMesh.STRIDE;
        float scroll = -time * .012F, stepV = MESH.vSpan / MESH.segments;
        for (int i = 0; i < MESH.segments; i++) {
            float v = i * stepV + scroll;
            int base = i*ringSize;
            for (int k = 0; k < sides; k++) {
                int j = base + k*TendrilMesh.STRIDE;
                int next = k+1 == sides ? base : j+TendrilMesh.STRIDE;
                float u0 = k/(float)sides, u1 = (k+1)/(float)sides;
                vertex(vc,pose,j,u0,v,light);
                vertex(vc,pose,next,u1,v,light);
                vertex(vc,pose,next+ringSize,u1,v+stepV,light);
                vertex(vc,pose,j+ringSize,u0,v+stepV,light);
            }
        }
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, int i, float u, float v, int light) {
        float[] s = MESH.vertices;
        vc.addVertex(pose, s[i],s[i+1],s[i+2]).setColor(255,255,255,255).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,s[i+3],s[i+4],s[i+5]);
    }
}
