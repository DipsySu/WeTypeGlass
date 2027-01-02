package io.github.wetypeglass;

import java.util.Random;

public final class CatNineTest {
    private static final CatLayout NINE = CatLayout.T9;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void near(float a, float b) {
        if (!Float.isFinite(a+b) || Math.abs(a-b) > .01f)
            throw new AssertionError(a+" != "+b);
    }

    private static void geometry() {
        // 1080 x 856 WeType 60201, measured relative to the top of the sheet.
        for (int i=0; i<9; i++) {
            int x = 314+i%3*226, y = new int[]{241,393,548}[i/3];
            check(NINE.slot(x*1272f/1080f,y*1272f/1080f,0)==i/3*10+i%3, "wrong physical cell");
        }
        for (float extra : new float[]{-21,-16,0,28,33}) {
            for (int r=0; r<3; r++) {
                float y = NINE.centerY(r,extra);
                for (float x : new float[]{0,120,236,502,768,1035,1150,1272,Float.NaN})
                    check(NINE.slot(x,y,extra)<0, "rail or gutter");
                for (int c=0; c<3; c++) {
                    float x = 370+266*c;
                    check(NINE.slot(x+107,y-62,extra)==r*10+c, "wide key");
                    check(NINE.slot(x,827+3.5f*extra,extra)<0, "footer");
                }
            }
        }
        check(NINE.slot(636,284,Float.NaN)<0 && NINE.slot(636,284,-23)<0, "bad height");
        check(NINE.visibleRows(556,0)==2 && NINE.visibleRows(752,0)==3,"preview crop");
    }

    private static void taps(CatMotion cat) {
        float origin = cat.perchX;
        int row = (int)cat.route.row();
        for (float extra : new float[]{-21,0,33}) {
            for (int i=0; i<9; i++) {
                float x = 370+266*(i%3), y = NINE.centerY(i/3,extra);
                check(cat.down(x,y,extra) && !cat.down(x+2,y-3,extra),"debounce");
                cat.advance(98);
                CatMotion.Paw paw = cat.left.stretch > 0 ? cat.left : cat.right;
                near(paw.stretch,1f);
                check(paw.hit > .9f,"no pad");
                boolean overhead = i/3 == row-1 && x == origin;
                near(Math.abs(origin+paw.x-x),overhead ? 82 : 0);
                near(paw.y+CatMotion.Y,y+42f+.22f*extra);
                check((cat.pitch<0)==(i/3<row),"wrong gaze");
                for (int k=0; k<6; k+=2)
                    near(Math.abs(origin+paw.guides[k]-x),133f);
                cat.advance(cat.tapDuration());
                check(!cat.jump(),"long press");
                cat.up();
                near(cat.perchX,origin);
            }
        }
    }

    private static void routes(int rows) {
        CatMotion cat = new CatMotion(new Random(331+rows));
        cat.setLayout(NINE,rows);
        int seen=0, previous=-1, last=1;
        boolean vertical=false;
        for (int trip=0; trip<200; trip++) {
            check(cat.jump(),"stuck");
            int legs = 0;
            while (cat.route.active()) {
                CatRoute.Point goal = cat.route.to;
                int end = goal.time;
                check(goal.row<rows && Math.abs(goal.row-cat.route.from.row)<=1,"hidden row");
                vertical |= goal.x == cat.route.from.x;
                int col = Math.round((goal.x-370f)/266f);
                near(370+266*col,goal.x);
                int next = 3*goal.row+col;
                check(col>=0 && col<3 && next!=previous && next!=last,"repeated or invalid roof");
                previous=last;
                last=next;
                cat.advance(end);
                near(cat.perchX,goal.x);
                legs++;
            }
            check(rows==1 ? legs==1 : legs>=2 && legs<=4,"route length");
            if (rows==3 && (seen & (1<<last))==0) taps(cat);
            seen |= 1<<last;
        }
        check(seen==(1<<(3*rows))-1,"unreachable key");
        check(rows==1 || vertical,"missing vertical jumps");
    }

    private static void changePage(int at) {
        CatMotion cat = new CatMotion(new Random(at));
        cat.setLayout(NINE,3);
        cat.jump();
        cat.advance(at%cat.route.duration());
        float x=cat.perchX, y=cat.route.row();
        check(cat.down(902,645,0),"in-flight reach");
        cat.advance(0);
        near(x,cat.perchX); near(y,cat.route.row());
        cat.advance(94);
        near(cat.perchX+cat.right.x,902);
        check(cat.down(370,284,0),"retarget");
        cat.advance(85);
        cat.setLayout(CatLayout.QWERTY,3);
        check(!cat.route.active() && cat.route.row()==0 && cat.perchX!=636,"stale route");
        near(cat.left.stretch+cat.right.stretch,0);
        check(cat.down(69,281,0),"Q missing after switch");
        cat.advance(82);
        near(cat.perchX+cat.left.x,69);
        cat.setLayout(NINE,3);
        check(!cat.down(69,281,0) && cat.jump(),"stale bubble or held key");
    }

    public static void main(String[] args) {
        geometry();
        for (int n=1; n<=3; n++) routes(n);
        for (int t=0; t<3000; t+=7) changePage(t);
    }
}
