package io.github.wetypeglass;

public final class BackspaceMotionTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void rest(BackspaceMotion m,long time) {
        check(m.advance(time)<0 && !m.visible(),"left a pose or scheduled a redraw at "+time);
    }

    private static void tapAndRepeat() {
        BackspaceMotion m = new BackspaceMotion();
        rest(m,0);
        check(!m.selected(true,1) && !m.pressed(false,2),"unrelated hint");
        check(m.pressed(true,10) && !m.pressed(true,11),"duplicate skin pressed");
        check(m.pressed(false,12) && !m.pressed(false,13),"duplicate skin released");
        // Both edges occurred before the first rendering callback.
        check(m.advance(48)==0 && m.travel>0 && m.gone<1,"bean must move before it disappears");
        check(m.advance(110)==0 && m.gone==1 && m.jaw==1 && m.turn==0,"missed the short tap");
        check(m.advance(183)==0 && m.jaw<1 && m.gone<1 && m.travel<0,"next dot reappears outside");
        rest(m,230);
        rest(m,600);

        m.pressed(true,700);
        m.pressed(false,730);
        m.advance(800);
        m.pressed(true,815);
        m.pressed(false,835);
        m.advance(915);
        check(m.jaw==1 && m.gone==1,"rapid second tap did not bite again");
        rest(m,1050);

        m.pressed(true,1200);
        check(m.advance(1450)>0 && !m.visible(),"no idle gap before repeat");
        long first = 1200+BackspaceMotion.HOLD;
        for (int i=0;i<10;i++) {
            long base = first+i*BackspaceMotion.REPEAT;
            check(m.advance(base)==0 && !m.visible(),"missing pellet between cycles");
            check(m.advance(base+110)==0 && m.jaw==1 && m.gone==1,"missed repeat");
            check(!m.selected(false,base+111) && !m.pressed(true,base+112),"unselected hint restarted cycle");
        }
        long finish = first+9*BackspaceMotion.REPEAT+114;
        m.pressed(false,finish);
        m.advance(finish+45);
        check(m.travel<=0 && m.jaw<1,"swallowed dot reversed on release");
        rest(m,finish+120);
        rest(m,finish+900);
    }

    private static void swipe() {
        BackspaceMotion m = new BackspaceMotion();
        m.pressed(true,1000);
        m.advance(1100);
        check(m.selected(true,1100) && !m.selected(true,1101),"selected twice");
        m.pressed(false,1110);
        check(!m.selected(false,1111),"hint removal cancelled flick");
        m.advance(1145);
        check(m.turn>0 && m.turn<1,"snapped to vertical");
        m.advance(1190);
        check(m.turn==1 && m.jaw==0 && m.gone==0,"no upward pellet");
        m.advance(1275);
        check(m.turn==1 && m.jaw==1 && m.gone==1,"quick flick missed its bite");
        rest(m,1420);
        m.pressed(true,2000);
        m.selected(true,2200);
        check(m.advance(2600)<0 && m.turn==1 && m.gone==0,"held selection should be stationary");
        check(m.selected(false,2710),"slide back ignored");
        rest(m,2850);
        rest(m,3500);
        check(m.selected(true,3510),"cannot re-select without lifting");
        m.advance(3610);
        check(m.turn==1,"second selection");
        m.clear();
        rest(m,4000);
        check(!m.pressed(false,4001) && !m.selected(true,4002),"panel switch left stale state");
    }

    private static void bounds() {
        // Sample each phase, including transitions at arbitrary release times.
        for (int release=0;release<=920;release+=13) {
            BackspaceMotion m = new BackspaceMotion();
            m.pressed(true,0);
            for (int i=0;i<release+400;i++) {
                if (i==release) m.pressed(false,i);
                if (i==43 || i==610) m.selected(true,i);
                if (i==171) m.selected(false,i);
                m.advance(i);
                check(m.jaw>=0 && m.jaw<=1 && m.gone>=0 && m.gone<=1 && m.turn>=0
                        && m.turn<=1 && m.travel>=-2.5f && m.travel<=19f,"pose out of range");
            }
            rest(m,release+410);
        }
    }

    public static void main(String[] args) {
        tapAndRepeat();
        swipe();
        bounds();
        System.out.println("Passed: single-dot bite, hold, flick, cancellation, rapid taps and idle scheduling");
    }
}
