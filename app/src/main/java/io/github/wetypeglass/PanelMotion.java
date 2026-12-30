package io.github.wetypeglass;

/** Project WeType's three-layer crossfade onto one visible page at a time. */
final class PanelMotion {
    private float previous = -1f;
    private int direction;
    private boolean fresh = true;
    private float originalY, offset;

    void reset() { previous = -1f; direction = 0; fresh = true; }

    // A second traversal before the next animation tick sees our opaque result,
    // not a reversal. The host's real endpoints also reset the translation.
    boolean owns(float grid, float mask, float keys, float y) {
        return direction != 0 && grid == (direction > 0 ? 1f : 0f)
                && mask == 1f-grid && keys == mask && y == offset;
    }

    int sample(float grid, float mask, float keys, float y, int height) {
        if (owns(grid,mask,keys,y)) return 0;
        // The grid travels about one tenth of the page height. Leave unrelated
        // fades and horizontal navigation alone.
        if (!(height > 0 && grid >= 0f && grid <= 1f && keys >= 0f && keys <= 1f
                && Math.abs(grid+keys-1f) < 0.001f && mask == keys
                && y <= 0f && Math.abs(y+0.10f*height*keys) < 0.03f*height*keys+1f)) {
            // A later endpoint may finish this unrecognised animation.
            // Only a newly attached trio can start at an endpoint again.
            fresh = false;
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
        offset = direction > 0 ? y * keys * keys / 3f : y;
        return direction;
    }

    float offset() { return offset; }
    int direction() { return direction; }
    float originalGrid() { return previous; }
    float originalY() { return originalY; }
}
