package dev.ellderly.venom.client.render;

/**
 * Camera-relative swept tube. Render-thread scratch, reused across successive ropes and frames.
 * No per-point allocations, camera queries or game state. Exposed to the standalone mesh checks.
 */
final class TendrilMesh {
    static final int MAX_SEGMENTS = 36, MAX_SIDES = 8;
    private static final double TAU = 2.0 * Math.PI;
    private static final float[][] COS = new float[MAX_SIDES + 1][MAX_SIDES],
            SIN = new float[MAX_SIDES + 1][MAX_SIDES];
    static {
        for (int k = 3; k <= MAX_SIDES; ++k)
            for (int i = 0; i < k; ++i) {
                COS[k][i] = (float) Math.cos(TAU * i / k);
                SIN[k][i] = (float) Math.sin(TAU * i / k);
            }
    }

    // Interleaved XYZ position / normal; the UV seam reuses vertex zero rather than resampling it.
    static final int STRIDE = 6;
    final float[] vertices = new float[(MAX_SEGMENTS + 1) * MAX_SIDES * STRIDE];
    private final float[] center = new float[(MAX_SEGMENTS + 1) * 3];
    int segments, sides;
    float vSpan;

    private static float clamp(float n, float min, float max) { return Math.max(min, Math.min(max, n)); }
    private static float inv(float q) { return (float)(1.0 / Math.sqrt(q)); }

    boolean build(float x, float y, float z, float dx, float dy, float dz,
                  float extension, float slack, float time, float radius) {
        segments = sides = 0;
        extension = clamp(extension, 0, 1);
        slack = clamp(slack, 0, 1);
        float length2 = dx*dx + dy*dy + dz*dz;
        if (!(length2 > 0.0025F && radius > 0 && extension > 0.01F)) return false;
        float length = (float)Math.sqrt(length2), span = length * extension;
        // Closest point *on the visible cord*: a line crossing the camera should stay detailed,
        // even if both the player and the anchor are distant. Include a margin for the sag.
        float u = clamp(-(x*dx + y*dy + z*dz) / length2, 0, extension);
        float cx = x+dx*u, cy = y+dy*u, cz = z+dz*u;
        float distance = Math.max(0, (float)Math.sqrt(cx*cx+cy*cy+cz*cz) - span*slack*0.13F);
        int band = distance < 18 ? 0 : distance < 48 ? 1 : 2;
        sides = band == 0 ? 8 : band == 1 ? 6 : 4;
        int cap = band == 0 ? MAX_SEGMENTS : band == 1 ? 24 : 14;
        segments = Math.min(cap, Math.max(4, 5 + (int)(span * (band == 0 ? 1.25F : band == 1 ? .75F : .42F))));
        vSpan = span * 0.45F;

        float fx = dx / length, fy = dy / length, fz = dz / length;
        // Fixed lateral reference for the whole cord, with a stable fallback near the vertical axis.
        float sx, sy, sz;
        if (Math.abs(fy) < .95F) {
            float inv = inv(fx*fx+fz*fz); sx = -fz*inv; sy = 0; sz = fx*inv;
        } else {
            float inv = inv(fy*fy+fz*fz); sx = 0; sy = fz*inv; sz = -fy*inv;
        }
        float bx = fy*sz - fz*sy, by = fz*sx - fx*sz, bz = fx*sy - fy*sx;
        float wobble = Math.min(span / 5, 1) * (.022F + .13F*slack + .27F*(1-extension));
        for (int i = 0; i <= segments; i++) {
            float t = i / (float)segments, env = 4*t*(1-t);
            float w = (float)Math.sin(t*9.5F - time*.48F) * wobble * env;
            float v = (float)Math.cos(t*8.5F - time*.38F) * wobble * env;
            int c = i*3;
            center[c]   = x + dx*extension*t + sx*w + bx*v;
            center[c+1] = y + dy*extension*t + sy*w + by*v - env*span*slack*.13F;
            center[c+2] = z + dz*extension*t + sz*w + bz*v;
        }

        for (int i = 0; i <= segments; i++) {
            int c = i*3, p = Math.max(0,c-3), n = Math.min(segments*3,c+3);
            float tx = center[n] - center[p], ty = center[n+1] - center[p+1], tz = center[n+2]-center[p+2];
            float t2 = tx*tx + ty*ty + tz*tz;
            if (t2 < 1e-12F) { tx = fx; ty = fy; tz = fz; }
            else { float inv = inv(t2); tx *= inv; ty *= inv; tz *= inv; }
            // Project the reference into the normal plane. The bend is small relative to the span.
            float d = sx*tx + sy*ty + sz*tz;
            float nx = sx-tx*d, ny=sy-ty*d, nz=sz-tz*d;
            float inv = inv(Math.max(1e-12F,nx*nx+ny*ny+nz*nz));
            nx*=inv; ny*=inv; nz*=inv;
            float qx = ty*nz-tz*ny, qy=tz*nx-tx*nz, qz=tx*ny-ty*nx;
            float t = i/(float)segments;
            float grip = Math.max(0,(t-.90F)*10);
            float travel = (float)Math.sin(t*22-time*.52F);
            float r = radius*(1.13F-.47F*t + .11F*travel*4*t*(1-t)
                    + grip*grip*(extension >= .99F ? .56F : -.39F));
            int out = i*sides*STRIDE;
            for (int k = 0; k < sides; k++, out += STRIDE) {
                float a = COS[sides][k], b = SIN[sides][k];
                float normalX=nx*a+qx*b, normalY=ny*a+qy*b, normalZ=nz*a+qz*b;
                vertices[out] = center[c]+normalX*r;
                vertices[out+1] = center[c+1]+normalY*r;
                vertices[out+2] = center[c+2]+normalZ*r;
                vertices[out+3]=normalX; vertices[out+4]=normalY; vertices[out+5]=normalZ;
            }
        }
        return true;
    }
}
