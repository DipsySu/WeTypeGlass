package io.github.wetypeglass;

public final class CatMotionTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void near(float a, float b) {
        check(Math.abs(a-b)<.01f, a+" != "+b);
    }

    private static void rest(CatMotion c) {
        near(c.left.x,-27); near(c.right.x,27);
        near(c.left.y,0); near(c.right.y,0);
        near(c.left.stretch+c.right.stretch,0); near(c.lift,0); near(c.lean,0);
    }

    public static void main(String[] args) {
        CatMotion c = new CatMotion();
        for (float extra : new float[]{-19, 0, 28, 32}) {
            int count = 0;
            for (int r=0;r<3;r++) for (int n=0;n<new int[]{10,9,7}[r];n++) {
                float x = switch (r) {
                    case 0 -> 69+126*n+Math.min(n,1);
                    case 1 -> 131+126*n;
                    default -> 256+126*n+Math.min(n,2);
                };
                float y=281+185*r+(r+.5f)*extra;
                check(c.down(x+2,y-3,extra),"missed key");
                check(!c.down(x-2,y+3,extra),"repeated layout");
                c.up();
                c.advance(91);
                CatMotion.Paw p = x<636 ? c.left : c.right;
                near(p.x+636,x); near(p.y+215,y+38+.22f*extra);
                check(p.hit>.8 && p.stretch==1,"no impact");
                c.advance(CatMotion.TAP_MS);
                rest(c);
                count++;
            }
            check(count==26,"incomplete layout");
        }
        for (float[] p : new float[][]{{0,0},{1182,651},{633,836},{96,649},{0,280},{640,100},
                {Float.NaN,281},{69,Float.NEGATIVE_INFINITY}}) check(!c.down(p[0],p[1],0),"non-letter");
        check(c.down(69,281,0),"first press");
        c.advance(65);
        float x=c.left.x, y=c.left.y;
        check(c.down(1204,281,0),"other paw blocked");
        c.advance(0); near(c.left.x,x); near(c.left.y,y);
        c.advance(86);
        check(c.right.x>500 && c.left.x<-27,"lost simultaneous motion");
        check(c.down(1106-28,281,0),"same paw retarget");
        x=c.right.x; c.advance(0); near(c.right.x,x);
        c.advance(366); rest(c);
        check(!c.down(1078,281,0),"long hold retriggered");
        check(!c.jump() && !c.down(1078,281,0),"idle hop retriggered a held letter");
        c.up(); check(c.down(1078,281,0),"repeated tap blocked");
        c.clear(); rest(c);
        c.jump(); c.advance(200); check(c.lift>13,"no hop");
        c.advance(405); check(c.blink>.9,"no blink");
        c.advance(506); rest(c);
    }
}
