import dev.ellderly.venom.core.SwingPhysics;
import dev.ellderly.venom.core.SwingPhysics.Motion;
import java.util.Random;

/** Dependency-free checks against the actual movement kernel used by Minecraft. Run tools/test-swing.sh. */
public final class SwingPhysicsCheck {
    private static int passes;
    private static void check(boolean pass, String what) {
        if (!pass) throw new AssertionError(what);
        ++passes;
    }
    private static double speed(Motion v) { return Math.sqrt(v.x()*v.x() + v.y()*v.y() + v.z()*v.z()); }
    private static double r(double x, double y, double z) { return Math.sqrt(x*x + y*y + z*z); }
    private static boolean near(double a, double b) { return Math.abs(a - b) < 1.0e-8; }

    public static void main(String[] args) {
        double length = 15;
        for (int i = 0; i < 200; i++) length = SwingPhysics.reel(length, 28, true, false);
        check(near(length, SwingPhysics.MIN_LENGTH), "minimum reel length");
        for (int i = 0; i < 200; i++) length = SwingPhysics.reel(length, 28, false, true);
        check(near(length, 28), "form-specific maximum reach");
        check(near(SwingPhysics.reel(10, 28, true, true),10), "opposed inputs cancel");

        Motion slack = SwingPhysics.step(0,-2,0, 0.4,0,0, 12,0,0,0.08);
        check(near(slack.x(),0.4*0.997) && near(slack.y(),-0.08*0.997), "slack rope must not pull or hold against gravity");
        Motion inward = SwingPhysics.step(0,-10,0, 0,0.5,0, 10,0,0,0);
        check(inward.y() > 0.49, "inward velocity must create slack");
        Motion taut = SwingPhysics.step(0,-10,0, 0.9,-1.0,0, 10,0,0,0.08);
        check(r(taut.x(), -10 + taut.y(), taut.z()) <= 10.0000001 && taut.x() > 0.8, "taut rope must redirect a fall without killing the forward arc");
        Motion under = SwingPhysics.step(0,-10,0, 0,0,0,10,1,0,0);
        Motion side = SwingPhysics.step(0,0,-10, 0,0,0,10,1,0,0);
        check(under.x() > side.x() * 1.6, "the bottom of the arc is the pumping window");
        Motion brake = SwingPhysics.step(0,-30,0, 2.5,0,0,30,-1,0,0);
        Motion drive = SwingPhysics.step(0,-30,0, 2.5,0,0,30,1,0,0);
        check(brake.x() < drive.x()-0.07 && drive.x() < 2.55, "brake stays effective near cruise speed");
        Motion stretched = SwingPhysics.step(0,-30,0, 0,0,0, 4,0,0,0);
        check(stretched.y() > 0 && stretched.y() <= 0.600001, "a blocked reel cannot catapult the player");
        Motion released = SwingPhysics.limited(1.1,0.31,-0.22);
        for (int i = 0; i < 150; i++) released = SwingPhysics.limited(released.x(),released.y(),released.z());
        check(near(released.x(),1.1) && near(released.y(),0.31) && near(released.z(),-0.22), "tapping release must never add kinetic energy");
        check(speed(SwingPhysics.limited(6,3,1)) < SwingPhysics.MAX_SPEED+1e-8, "release speed limit");
        check(speed(SwingPhysics.limited(Double.NaN,0,0)) == 0, "non-finite velocity recovery");

        Random random = new Random(1701);
        double x=0,y=-20,z=0, rope=20;
        Motion v = new Motion(1.2,0,0);
        for(int tick=0;tick<20000;tick++){
            rope = SwingPhysics.reel(rope, 44, random.nextInt(5)==0, random.nextInt(4)==0);
            v = SwingPhysics.step(x,y,z,v.x(),v.y(),v.z(),rope,random.nextDouble(-1,1),random.nextDouble(-1,1),0.08);
            x += v.x(); y += v.y(); z += v.z();
            if (!(speed(v) <= SwingPhysics.MAX_SPEED + 1e-8 && r(x,y,z) <= rope + 1e-7))
                throw new AssertionError("tick "+tick+" exceeded constraint: radius="+r(x,y,z)+" rope="+rope+" speed="+speed(v));
        }
        check(true, "20,000-tick seeded reel/steer stress run");
        System.out.println("PASS: " + passes + " swing physics checks (including 20,000 simulated ticks)");
    }
}
