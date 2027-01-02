package io.github.wetypeglass;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class CatRooftopTest {
    private static final String[] LETTERS = {"QWERTYUIOP","ASDFGHJKL","ZXCVBNM"};

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void near(float x, float y) {
        if (Math.abs(x-y) > .01f || !Float.isFinite(x+y)) throw new AssertionError(x+" != "+y);
    }

    private static int landing(CatMotion cat) {
        int row = Math.round(cat.route.row());
        near(row,cat.route.row());
        for (int col = 0; col < LETTERS[row].length(); col++) {
            if (cat.perchX == CatMotion.keyX(row,col)) return LETTERS[row].charAt(col);
        }
        throw new AssertionError("between keys at "+cat.perchX);
    }

    private static void taps(CatMotion cat, float extra) {
        int roof = landing(cat);
        int source = (int)cat.route.row();
        for (int r = 0; r < LETTERS.length; r++) {
            float y = 281f+185f*r+(r+.5f)*extra;
            for (int i = 0; i < LETTERS[r].length(); i++) {
                float key = CatMotion.keyX(r,i);
                check(cat.down(key,y,extra),"letter ignored");
                CatMotion.Paw paw = key < cat.perchX ? cat.left : cat.right;
                cat.advance(97);
                near(cat.perchX+paw.x,key);
                near(CatMotion.Y+paw.y,y+38f+.22f*extra);
                near(paw.stretch,1f);
                check(paw.hit>.9f,"missing hit");
                if (r < source) {
                    check(cat.pitch < 0f,"must look up");
                    check(paw.guides[5] > paw.y,"approach higher key from below");
                } else {
                    check(cat.pitch > 0f,"must look down");
                    check(paw.guides[5] < paw.y,"approach lower key from above");
                }
                cat.advance(cat.tapDuration());
                check(!cat.jump(),"held through landing");
                cat.up();
                check(landing(cat)==roof,"tap displaced a resting cat");
            }
        }
    }

    private static void routes(int rows) {
        Set<Integer> stops = new HashSet<>();
        CatMotion cat = new CatMotion(new Random(746+rows));
        cat.setRows(rows);
        int last = -1, before = -1;
        for (int i=0; i<240; i++) {
            check(cat.jump() && !cat.jump(),"trip overlap");
            CatRoute route = cat.route;
            int legs = 0;
            boolean changed = false;
            while (route.active()) {
                int start = route.from.time, end = route.to.time;
                int sign = (int)Math.signum(route.to.x-route.from.x);
                check(sign!=0 && end>start && route.to.row<rows,"invalid step");
                check(Math.abs(route.to.row-route.from.row)<=1,"skipped floor");
                changed |= route.to.row!=route.from.row;
                float x=cat.perchX, level=route.row(), yaw=cat.look, pitch=cat.pitch;
                for (int t=start; t<end; t+=4) {
                    cat.advance(t);
                    check(Math.abs(cat.perchX-x)<7.1f && Math.abs(route.row()-level)<.023f,"position jump");
                    check(Math.abs(cat.look-yaw)<.11f && Math.abs(cat.pitch-pitch)<.1f,"head snapped");
                    check(route.row()>=0 && route.row()<=rows-1,"outside keyboard");
                    if (t-start >= .14f*(end-start) && t-start <= .15f*(end-start)) {
                        near(cat.perchX,route.from.x);
                        check(cat.look*sign>.4f,"gaze must lead");
                    }
                    x=cat.perchX; level=route.row(); yaw=cat.look; pitch=cat.pitch;
                }
                cat.advance(end);
                int key = landing(cat);
                check(key!=before && key!=last,"returned to same roof too soon");
                before=last; last=key;
                near(cat.lift,0);
                legs++;
            }
            check(changed && legs>=2 && legs<=4,"missing multi-hop");
            if (stops.add(landing(cat)) && rows==3) {
                for (float extra : new float[]{-21,0,33}) taps(cat,extra);
            }
        }
        check(stops.size()==(rows==2?19:26),"not all visible rooftops reachable "+stops.size());
    }

    private static void interrupt(int seed, int at) {
        CatMotion cat = new CatMotion(new Random(seed));
        cat.setRows(3);
        cat.jump();
        cat.advance(at%cat.route.duration());
        float x=cat.perchX, row=cat.route.row(), gaze=cat.look, pitch=cat.pitch;
        float end=cat.route.to.x, level=cat.route.to.row;
        float key = x < 636 ? 1204 : 69;
        check(cat.down(key,281,0),"interrupted jump");
        CatMotion.Paw first = key > x ? cat.right : cat.left;
        cat.advance(0);
        near(x,cat.perchX); near(row,cat.route.row());
        near(gaze,cat.look); near(pitch,cat.pitch);
        for (int ms=80; ms<146; ms+=7) {
            cat.advance(ms);
            near(first.x+cat.perchX,key);
            near(first.y+CatMotion.Y,319);
            near(first.stretch,1);
        }
        cat.up();
        check(cat.down(510,651,0),"second tap");
        CatMotion.Paw next = cat.perchX > 510 ? cat.left : cat.right;
        cat.advance(100);
        near(cat.perchX+next.x,510); near(next.y+CatMotion.Y,689);
        cat.advance(cat.tapDuration());
        near(cat.perchX,end); near(cat.route.row(),level);
        check(!cat.route.active() && !cat.jump(),"must pause after current leg");
        cat.clear();
        near(cat.route.row(),0); near(cat.left.stretch+cat.right.stretch,0);
        check(cat.jump(),"stuck after clearing");
        cat.setRows(2);
        check(!cat.route.active() && cat.route.row()==0,"resize during a trip");
    }

    public static void main(String[] args) {
        check(CatMotion.visibleRows(556,0)==2,"collapsed preview");
        check(CatMotion.visibleRows(752,0)==3,"studio");
        check(CatMotion.visibleRows(1008,0)==3,"keyboard");
        check(CatMotion.visibleRows(330,0)==1,"very short preview");
        routes(2);
        routes(3);
        for (int seed=0; seed<16; seed++)
            for (int t=0; t<2600; t+=19) interrupt(seed,t);
    }
}
