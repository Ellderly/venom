package dev.ellderly.venom.client.render;

import java.util.Random;

/** No Minecraft boot or display needed. Run with tools/check-visuals.sh. */
public final class TraversalVisualChecks {
    private static int checks;
    private static void ok(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checks++;
    }

    private final TendrilMesh mesh = new TendrilMesh();

    private void tube(float x,float y,float z,float dx,float dy,float dz,float ext,float slack,float time) {
        boolean built=mesh.build(x,y,z,dx,dy,dz,ext,slack,time,.052F);
        ok(built,"valid tube rejected");
        int n=mesh.segments, k=mesh.sides;
        float[] a=mesh.vertices;
        ok(n>=4 && n<=36 && k>=4 && k<=8, "mesh budget");
        double[] ends={x,y,z,x+ext*dx,y+ext*dy,z+ext*dz};
        for (int i=0;i<=n;i++) {
            double mx=0,my=0,mz=0;
            for (int j=0;j<k;j++) {
                int v=6*(i*k+j);
                for (int f=0;f<6;f++) ok(Float.isFinite(a[v+f]), "finite vertex");
                float xx=a[v+3], yy=a[v+4], zz=a[v+5];
                ok(Math.abs(xx*xx+yy*yy+zz*zz-1) < .00005F, "unit normal");
                mx+=a[v]; my+=a[v+1]; mz+=a[v+2];
            }
            if (i==0 || i==n) {
                int e=i==0?0:3;
                ok(Math.abs(mx/k-ends[e])+Math.abs(my/k-ends[e+1])+Math.abs(mz/k-ends[e+2]) < .0001, "fixed endpoints");
            }
        }
        // Check quad winding used by the vanilla renderer. Cross of first quad's AB and AC
        // should point out of the tube, not into it (important for shader packs).
        int c=6*(k+1);
        double ax=a[6]-a[0],ay=a[7]-a[1],az=a[8]-a[2];
        double bx=a[c]-a[0],by=a[c+1]-a[1],bz=a[c+2]-a[2];
        if (ext>.5F) ok((ay*bz-az*by)*a[3]+(az*bx-ax*bz)*a[4]+(ax*by-ay*bx)*a[5]>0, "outward normal/winding");
    }

    private void run() {
        ok(!mesh.build(0,0,0,0,0,0,1,0,0,.052F), "zero length");
        ok(!mesh.build(0,0,0,1,0,0,0,0,0,.052F), "hidden cord");
        float[] identity = mesh.vertices;
        tube(0,0,0,0,56,0,1,0,0);
        int near=4*mesh.sides*mesh.segments;
        tube(70,0,0,0,56,0,1,0,0);
        int far=4*mesh.sides*mesh.segments;
        ok(far<near*.25, "far LOD"); ok(far==224 && near==1152, "expected 56-block LOD budget");
        tube(-28,0,0,56,0,0,1,0,0);
        ok(mesh.sides==8, "cord passing camera must not use distant LOD");
        tube(1,5,1,0,-30,0,1,1,187.1F);
        tube(1,1,1,0,.01F,20,.12F,1,22.3F);
        tube(1,1,1,0,.08F,0,.02F,1,22.3F);
        Random rng=new Random(37741);
        for(int i=0;i<300;i++)
            tube(rng.nextFloat(-130,130),rng.nextFloat(-3,8),rng.nextFloat(-15,15),
                    rng.nextFloat(-29,29),rng.nextFloat(-43,43),rng.nextFloat(-27,27),
                    rng.nextFloat(.03F,1F),rng.nextFloat(),rng.nextFloat(-20,89999));
        ok(identity == mesh.vertices, "workspace is reused");

        TraversalBeat a=new TraversalBeat();
        a.tick(true,false,true,true,false,0,0,0,0);
        a.tick(true,true,true,false,false,.2F,.1F,1.1,0);
        ok(a.catchPose==1 && a.release==0,"attach catch");
        for(int i=0;i<8;i++) a.tick(true,true,true,false,false,.2F,.58F,1.7,14);
        ok(a.drive>.9 && a.rise>.5 && a.bank>.5 && a.catchPose==0,"swing ascent & turn");
        a.tick(true,true,false,false,false,.1,.1,1.7,0);
        ok(a.catchPose==1 && a.releasedHand()==-1,"hand switch");
        a.tick(true,false,false,false,false,0,.8,1.3,0);
        ok(a.release==1 && a.releasedHand()==-1,"release right after switch");
        for(int i=0;i<12;i++) a.tick(true,false,false,false,false,0,-1.05,1.3,0);
        ok(a.release==0,"release recovery ends");
        a.tick(true,false,false,true,false,.2,-.05,.05,0);
        ok(a.impact>.8,"landing load");
        for(int i=0;i<9;i++) a.tick(true,false,true,true,false,0,0,0,0);
        ok(a.impact==0,"no repeated landing");
        a.tick(true,true,true,false,false,1,0,0,0);
        a.tick(true,false,true,false,true,1,0,0,0);
        ok(a.release==0,"no overriding glide or cling");
        a.tick(true,true,true,false,false,0,-4,0,0);
        a.tick(true,false,true,true,false,0,-30,0,0);
        ok(a.impact==0 && a.oldDrive==0 && a.oldRelease==0,"teleport clears samples");
        a.tick(false,true,true,false,false,1,0,0,0);
        ok(a.catchPose==0 && a.drive==0,"dormant form uses vanilla pose");

        System.out.printf("OK %,d checks. 56-block tendril: old 1232 vertices, new %d near / %d far.%n",checks,near,far);
    }
    public static void main(String[] args) { new TraversalVisualChecks().run(); }
}
