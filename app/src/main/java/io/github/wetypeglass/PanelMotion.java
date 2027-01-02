package io.github.wetypeglass;

/** Project WeType's three-layer crossfade onto one visible page at a time. */
final class PanelMotion {
    private static final String KEYBOARD = "com.tencent.wetype.plugin.hld.keyboard.";

    // The expanded list is shared by English and Pinyin. Only the
    // Chinese layout has the visible Pinyin rail on its left.
    static boolean resetPinyin(String page, boolean pinyinRail) {
        return (KEYBOARD+"selfdraw.S2ChineseQwertyKeyboard").equals(page)
                || (KEYBOARD+"selfdraw.S1ChineseT9Keyboard").equals(page)
                || (KEYBOARD+"selfdraw.S9DoublePinQwertyKeyboard").equals(page)
                || (pinyinRail && (KEYBOARD+"S6AlternativeWordsKeyboard").equals(page));
    }

    // On 60201 the two headers are separate RecyclerViews. A missing or
    // unfamiliar strip gives no evidence about which page is still showing.
    static boolean outgoingHeader(boolean opening, int sheet, int width, int height,
                                  int count, int first, int second) {
        if (sheet <= 0) return false;
        float unit = 1272f/sheet;
        if (Math.abs(height*unit-188f) > 4f) return false;
        if (opening) return count >= 5 && count <= 8 && Math.abs(width*unit-877f) <= 9f
                && Math.abs(first*unit-153f) <= 3f && Math.abs(second*unit-153f) <= 3f;
        return count == 2 && width == sheet && Math.abs(Math.min(first,second)*unit-168f) <= 6f
                && Math.abs(Math.max(first,second)*unit-392f) <= 8f;
    }

    static boolean handwritingHeight(float tall) {
        return Math.abs(tall-1311f) <= 3f || Math.abs(tall-622f) <= 3f;
    }

    // The editable toolbar spans the collapse button's slot. When WeType
    // restores that button the first layout can leave a 35-unit scroll,
    // with part of a seventh cell visible. Never snap an ordinary drag.
    static int toolbarScroll(int sheet, int previousWidth, int width, int height,
                             int count, int pitch, int padding, int first) {
        if (sheet <= 0 || count != 7) return 0;
        float unit = 1272f/sheet;
        if (Math.abs(previousWidth*unit-1072f) > 2f || Math.abs(width*unit-877f) > 2f
                || Math.abs(height*unit-188f) > 2f || Math.abs(pitch*unit-153f) > 2f
                || Math.abs(padding*unit+24f) > 2f || Math.abs((padding-first)*unit-35f) > 1f)
            return 0;
        return first-padding;
    }

    // The sheet can resize in the same traversal as a handoff. Check the
    // current page, without waiting for a later inset or restarting the listener.
    static int referenceHeight(String grid,String keys,int width,int height) {
        if (width <= 0 || height <= 0) return 0;
        float page = height*1272f/width;
        // Both handwriting layouts animate relative to the standard grid.
        if (Math.abs(page-354f) <= 3f)
            return (KEYBOARD+"S10SettingsKeyboard").equals(grid)
                    && (KEYBOARD+"selfdraw.HandWriteFullScreenKeyboard").equals(keys)
                    ? Math.round(width*740f/1272f) : 0;
        boolean canvas = Math.abs(page-1043f) <= 3f;
        if (!supports(grid,keys,canvas)) return 0;
        return canvas ? Math.round(width*740f/1272f) : height;
    }

    static boolean supports(String grid,String keys,boolean handwriting) {
        if (!handwriting) return supports(grid,keys);
        return (KEYBOARD+"S10SettingsKeyboard").equals(grid)
                && (KEYBOARD+"selfdraw.HandWriteKeyboard").equals(keys);
    }

    // Only layouts with a verified three-layer handoff on WeType 60201.
    static boolean supports(String grid, String keys) {
        return (KEYBOARD+"S10SettingsKeyboard").equals(grid)
                && ((KEYBOARD+"selfdraw.S2ChineseQwertyKeyboard").equals(keys)
                || (KEYBOARD+"selfdraw.S1ChineseT9Keyboard").equals(keys)
                || (KEYBOARD+"selfdraw.S3EnglishQwertyKeyboard").equals(keys)
                || (KEYBOARD+"selfdraw.S7StrokeT9Keyboard").equals(keys)
                || (KEYBOARD+"selfdraw.S9DoublePinQwertyKeyboard").equals(keys));
    }

    private float previous = -1f;
    private int direction;
    private boolean fresh = true, stationaryClose;
    private float originalY, offset;

    void reset() { previous = -1f; direction = 0; fresh = true; stationaryClose = false; }

    // A second traversal before the next animation tick sees our opaque result,
    // not a reversal. The host's real endpoints also reset the translation.
    boolean owns(float grid, float mask, float keys, float y) {
        return direction != 0 && grid == (direction > 0 ? 1f : 0f)
                && mask == 1f-grid && keys == mask && y == offset;
    }

    int sample(float grid, float mask, float keys, float y, int height) {
        return sample(grid,mask,keys,y,height,0);
    }

    int sample(float grid, float mask, float keys, float y, int height, int width) {
        if (owns(grid,mask,keys,y)) return 0;
        // On 60201 the opening and closing animations can each retain the
        // handwriting page's travel, even after returning to QWERTY. Match
        // the two measured curves separately, never the gap between them.
        // On a resized sheet WeType centres a fixed-height grid. Each two
        // pixels of extra page height add one pixel of travel. Keep the
        // projected lead-in tied to the original header, not the row height.
        float page = width > 0 ? height*1272f/width : 740f;
        boolean resized = page >= 660f && page <= 868f && Math.abs(page-740f) > 4f;
        float scale = resized ? width/1272f : height/740f;
        float travel = (height-594f*scale)*.5f;
        boolean adjusted = resized && Math.abs(y+travel*keys) < 1f;
        boolean regular = Math.abs(y+74f*scale*keys) < 22.2f*scale*keys+1f;
        boolean extended = Math.abs(y+224.5f*scale*keys) < 1f;
        // Closing tools on full-screen handwriting can leave a zero-travel
        // close animator on the next layout. Require its visible start and
        // continuous closing direction, never adopt an arbitrary flat fade.
        // A fast reversal reaches the same endpoint without detaching the trio.
        boolean gridVisible = grid == 1f && keys == 0f && (fresh || previous >= 0f);
        stationaryClose = y == 0f && (gridVisible || (stationaryClose && grid <= previous));
        if (!(height > 0 && grid >= 0f && grid <= 1f && keys >= 0f && keys <= 1f
                && Math.abs(grid+keys-1f) < 0.001f && mask == keys
                && y <= 0f && (regular || adjusted || extended || stationaryClose))) {
            // A later endpoint may finish this unrecognised animation.
            // Only a newly attached trio can start at an endpoint again.
            fresh = false;
            stationaryClose = false;
            previous = -1f;
            direction = 0;
            return 0;
        }
        // On 4.0.2 both pages and the scrim are visible together only
        // during the handoff. Its first endpoint already tells us which
        // surface to show. Don't spend a frame redrawing the outgoing page.
        if (grid == 0f || grid == 1f) {
            if (fresh) direction = grid == 0f ? 1 : -1;
            else if (previous != grid) direction = 0;
        } else if (previous < 0f) direction = 0;
        else if (grid != previous) direction = grid > previous ? 1 : -1;
        fresh = false;
        previous = grid;
        originalY = y;
        // Keep the first row clear of the toolbar and settle early on the
        // host curve. No extra animator, frame requests or captured content.
        float openingY = regular && !adjusted ? y : -73f*scale*keys;
        offset = direction > 0 ? openingY * keys * keys / 3f : y;
        return direction;
    }

    float offset() { return offset; }
    int direction() { return direction; }
    float originalGrid() { return previous; }
    float originalY() { return originalY; }
}
