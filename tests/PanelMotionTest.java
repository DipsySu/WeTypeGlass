package io.github.wetypeglass;

public final class PanelMotionTest {
    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static int tick(PanelMotion motion, float progress) {
        float keys = 1f-progress;
        return motion.sample(progress,keys,keys,-73f*keys,740);
    }

    public static void main(String[] args) {
        check(PanelMotion.outgoingHeader(true,1080,740,160,6,130,130), "ordinary toolbar at 480 dpi");
        check(PanelMotion.outgoingHeader(true,1272,877,188,6,153,153), "ordinary toolbar at 560 dpi");
        check(PanelMotion.outgoingHeader(false,1080,1080,160,2,144,336), "wide tools header");
        check(!PanelMotion.outgoingHeader(true,1080,1080,160,2,144,336)
                && !PanelMotion.outgoingHeader(false,1080,740,160,6,130,130), "header already changed");
        check(!PanelMotion.outgoingHeader(true,1080,913,160,7,130,130)
                && !PanelMotion.outgoingHeader(false,1080,1080,160,2,144,150)
                && !PanelMotion.outgoingHeader(false,1080,1080,160,3,144,336)
                && !PanelMotion.outgoingHeader(true,0,0,0,0,0,0), "unknown or editing toolbar");
        check(PanelMotion.toolbarScroll(1272,1072,877,188,7,153,-24,-59) == -35, "clipped toolbar on Done");
        check(PanelMotion.toolbarScroll(636,536,439,94,7,77,-12,-30) == -18, "scaled toolbar on Done");
        check(PanelMotion.toolbarScroll(1272,877,877,188,7,153,-24,-59) == 0, "horizontal drag");
        check(PanelMotion.toolbarScroll(1272,1072,877,188,7,153,-24,-24) == 0, "already aligned");
        check(PanelMotion.toolbarScroll(1272,1072,877,188,7,153,-24,-91) == 0, "user scroll");
        check(PanelMotion.toolbarScroll(1272,1072,877,188,6,153,-24,-59) == 0, "short toolbar");
        check(PanelMotion.toolbarScroll(1272,1072,877,188,7,150,-24,-59) == 0, "unknown spacing");
        check(PanelMotion.toolbarScroll(0,1072,877,188,7,153,-24,-59) == 0, "unmeasured toolbar");
        String base = "com.tencent.wetype.plugin.hld.keyboard.";
        String grid = base+"S10SettingsKeyboard";
        String doublePin = base+"selfdraw.S9DoublePinQwertyKeyboard";
        String expanded = base+"S6AlternativeWordsKeyboard";
        check(PanelMotion.resetPinyin(doublePin,false), "double Pinyin tryout");
        check(PanelMotion.resetPinyin(base+"selfdraw.S1ChineseT9Keyboard",false), "nine-key tryout");
        check(PanelMotion.resetPinyin(base+"selfdraw.S2ChineseQwertyKeyboard",false), "Pinyin tryout");
        check(PanelMotion.resetPinyin(expanded,true) && !PanelMotion.resetPinyin(expanded,false),
                "expanded candidates must include a visible Pinyin rail");
        for (String page : new String[]{grid,null,base+"selfdraw.S4NumberKeyboard",
                base+"selfdraw.S3EnglishQwertyKeyboard",base+"selfdraw.S2ChineseQwertyKeyboardOther"})
            check(!PanelMotion.resetPinyin(page,true), "keep the selected panel on clear");
        check(PanelMotion.supports(grid,doublePin), "Double Pinyin also needs a single visible page");
        check(PanelMotion.supports(grid,base+"selfdraw.S2ChineseQwertyKeyboard"), "Chinese QWERTY");
        check(PanelMotion.supports(grid,base+"selfdraw.S1ChineseT9Keyboard"), "Chinese T9");
        check(PanelMotion.supports(grid,base+"selfdraw.S3EnglishQwertyKeyboard"), "English QWERTY");
        check(PanelMotion.supports(grid,base+"selfdraw.S7StrokeT9Keyboard"), "Stroke T9");
        check(!PanelMotion.supports(grid,base+"selfdraw.S7StrokeT9Keyboard",true),
                "stroke is not handwriting");
        check(PanelMotion.supports(grid,base+"selfdraw.HandWriteKeyboard",true), "handwriting");
        check(!PanelMotion.supports(grid,base+"selfdraw.HandWriteKeyboard"),
                "handwriting is not a regular keyboard");
        check(!PanelMotion.supports(grid+"Other",base+"selfdraw.HandWriteKeyboard",true)
                && !PanelMotion.supports(grid,base+"selfdraw.HandWriteKeyboardOther",true),
                "unverified handwriting pages");
        check(PanelMotion.handwritingHeight(1311f)
                && PanelMotion.handwritingHeight(1308f)
                && PanelMotion.handwritingHeight(1314f), "handwriting height bounds");
        check(!PanelMotion.handwritingHeight(1307.9f)
                && !PanelMotion.handwritingHeight(1314.1f)
                && !PanelMotion.handwritingHeight(740f),
                "handwriting height rejects other sheets");
        check(!PanelMotion.supports(grid,doublePin+"Other") && !PanelMotion.supports(grid+"Other",doublePin)
                && !PanelMotion.supports(grid,base+"selfdraw.UnknownQwertyKeyboard"), "unverified pages");

        String full = base+"selfdraw.HandWriteFullScreenKeyboard";
        String half = base+"selfdraw.HandWriteKeyboard";
        check(PanelMotion.handwritingHeight(619) && PanelMotion.handwritingHeight(625)
                        && !PanelMotion.handwritingHeight(618) && !PanelMotion.handwritingHeight(626),
                "compact handwriting sheet height");
        check(PanelMotion.referenceHeight(grid,full,1272,354) == 740
                && PanelMotion.referenceHeight(grid,half,1272,1043) == 740
                && PanelMotion.referenceHeight(grid,full,636,177) == 370
                && PanelMotion.referenceHeight(grid,doublePin,1272,740) == 740,
                "switch between standard, tall and compact pages during resize");
        check(PanelMotion.referenceHeight(grid,full,1272,740) == 0
                && PanelMotion.referenceHeight(grid,half,1272,354) == 0
                && PanelMotion.referenceHeight(grid,full,1272,1043) == 0
                && PanelMotion.referenceHeight(grid,doublePin,1272,354) == 0
                && PanelMotion.referenceHeight(grid+"Other",full,1272,354) == 0
                && PanelMotion.referenceHeight(grid,full,0,354) == 0,
                "reject mismatched or unmeasured pages");

        // WeType can keep the taller sheet's travel on a 740 px grid. The
        // two directions can even have different travel in one session.
        PanelMotion tall = new PanelMotion();
        check(tall.sample(0,1,1,-224.5f,740) == 1, "open with handwriting travel");
        check(tall.originalY() == -224.5f && tall.offset() > -25f && tall.offset() < -24f,
                "keep host origin but limit projected travel");
        check(tall.sample(1,0,0,tall.offset(),740) == 0 && tall.direction() == 1,
                "repeat handwriting traversal");
        check(tall.sample(.18830001f,.8117f,.8117f,-182.22665f,740) == 1,
                "tall opening after changing keyboards");
        check(tall.sample(1,0,0,0,740) == 0, "host owns tall endpoint");
        check(tall.sample(.9876571f,.0123429f,.0123429f,-2.77198f,740) == -1,
                "close with handwriting travel");
        check(tall.sample(.5f,.5f,.5f,-112.25f,740) == -1 && tall.offset() == -112.25f,
                "retain unmodified hidden grid position");
        check(tick(tall,.7f) == 1, "reverse to ordinary travel");
        tall.reset();
        check(tick(tall,0) == 1 && tick(tall,1) == 0
                        && tall.sample(.5f,.5f,.5f,-112.25f,740) == -1,
                "ordinary opening then tall closing");
        tall.reset();
        check(tall.sample(0,1,1,-112.25f,370) == 1, "scale tall travel with the sheet");
        check(tall.sample(.5f,.5f,.5f,-75f,740) == 0 && tall.direction() == 0,
                "reject travel in between the two measured curves");
        check(tall.sample(.55f,.45f,.5f,-112.25f,740) == 0 && tall.direction() == 0,
                "tall travel cannot override mismatched scrim or alpha");

        // First closing from the 622 px full-screen handwriting strip can
        // leave a stationary closing animator installed for other keyboards.
        PanelMotion fixed = new PanelMotion();
        check(fixed.sample(1,0,0,0,740) == -1
                && fixed.sample(.97727144f,.022728572f,.022728572f,0,740) == -1
                && fixed.sample(.5f,.5f,.5f,0,740) == -1, "verified stationary close");
        check(fixed.sample(0,1,1,0,740) == 0 && fixed.direction() == -1,
                "same projected frame must not interrupt close");
        check(fixed.sample(.6f,.4f,.4f,0,740) == 0 && fixed.direction() == 0,
                "stationary close cannot authorise an opening");
        fixed.reset();
        check(fixed.sample(.6f,.4f,.4f,0,740) == 0 && fixed.sample(.4f,.6f,.6f,0,740) == 0,
                "stationary fade without a verified start");
        fixed.reset();
        check(tick(fixed,1) == -1 && tick(fixed,.9f) == -1
                && fixed.sample(.5f,.5f,.5f,0,740) == 0 && fixed.direction() == 0,
                "moving close cannot turn into an unrelated stationary fade");
        fixed.reset();
        check(fixed.sample(0,1,1,-224.5f,740) == 1
                && fixed.sample(.99843f,.00157f,.00157f,-.3528f,740) == 1
                && tick(fixed,1) == 0 && tick(fixed,1) == 0,
                "rapid reversal reaches a settled grid without detaching the pages");
        check(fixed.sample(.9985f,.0015f,.0015f,0,740) == -1
                && fixed.sample(.9757f,.0243f,.0243f,0,740) == -1
                && fixed.sample(.39f,.61f,.61f,0,740) == -1,
                "same pages close without translation after an extended opening");

        PanelMotion m = new PanelMotion();
        check(tick(m,0) == 1, "show the grid on the first measured frame");
        float y = m.offset();
        check(y > -25f && y < -24f && m.originalY() == -73f, "first grid position and restore point");
        check(m.sample(1,0,0,y,740) == 0 && m.originalGrid() == 0 && m.direction() == 1,
                "repeat traversal must not restart feedback");
        check(tick(m,0) == 1 && m.offset() == y, "host repeated the opening start");
        for (float p : new float[]{.00545714f,.01234286f,.02272857f,.159657f,.662886f,.99998f}) {
            check(tick(m,p) == 1, "opening");
            check(m.offset() > y && m.offset() < 0, "first row clear and moving down");
            y = m.offset();
            check(m.owns(1,0,0,y) && m.sample(1,0,0,y,740) == 0, "repeat traversal");
            check(m.originalGrid() == p && m.originalY() == -73f*(1-p), "interrupt snapshot");
        }
        check(!m.owns(1,0,0,0) && tick(m,1) == 0, "host owns settled grid");
        check(tick(m,1) == 0, "a repeated endpoint must not start another transition");
        m.reset();
        check(tick(m,1) == -1, "show the keyboard on the first measured frame");
        check(m.owns(0,1,1,0) && m.originalGrid() == 1 && m.originalY() == 0, "closing restore point");
        check(tick(m,1) == -1, "host repeated the closing start");
        for (float p : new float[]{.9988f,.91f,.1f,.0001f}) {
            check(tick(m,p) == -1, "closing");
            check(m.sample(0,1,1,m.offset(),740) == 0, "repeat closing frame");
        }
        check(tick(m,0) == 0, "host owns settled keyboard");
        check(tick(m,0) == 0, "keyboard endpoint stays settled");
        check(tick(m,.4f) == 1 && tick(m,.2f) == -1 && tick(m,.3f) == 1, "reverse in flight");
        check(tick(m,1) == 0 && tick(m,.998f) == -1, "reverse after skipped tail");
        m.reset();
        check(!m.owns(0,1,1,m.offset()) && tick(m,.4f) == 0, "no stale direction after detach");
        check(tick(m,.5f) == 1, "mid-animation attach waits for a direction");
        m.reset();
        check(tick(m,0) == 1 && tick(m,1) == 0, "single-frame opening");
        m.reset();
        check(tick(m,1) == -1 && tick(m,0) == 0, "single-frame closing");
        m.reset();
        check(m.sample(.5f,.4f,.5f,-36f,740) == 0, "other scrim");
        check(tick(m,1) == 0 && m.direction() == 0, "invalid transition ending is not a new close");
        check(m.sample(.5f,.4f,.4f,-36f,740) == 0, "unrelated alpha");
        check(m.sample(.5f,.5f,.5f,0,740) == 0, "other fade");
        check(m.sample(.5f,.5f,.5f,-36f,0) == 0, "unmeasured page");
        check(m.sample(Float.NaN,1f,1f,0,740) == 0, "invalid progress");
        System.out.println("Passed: panel opening, closing, repeat draws, interruption, rapid reversal and fallback");
    }
}
