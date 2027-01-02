package io.github.wetypeglass;

/** Letter-cap geometry in the glass shader's 1272-wide design coordinates. */
enum CatLayout {
    QWERTY, T9;

    int columns(int row) {
        if (this == T9) return 3;
        return row == 0 ? 10 : row == 1 ? 9 : 7;
    }

    float centerX(int row, int column) {
        if (this == T9) return 370f + 266f*column;
        return switch (row) {
            case 0 -> 69f + 126f*column + Math.min(column,1);
            case 1 -> 131f + 126f*column;
            default -> 256f + 126f*column + Math.min(column,2);
        };
    }

    float centerY(int row, float extra) {
        if (this == QWERTY) return 281f + 185f*row + (row+.5f)*extra;
        // Same compact-row correction as glass_sheet.agsl's five-column grid.
        float trim = Math.max(-1f, Math.min(1f,extra/16f));
        float y = row == 0 ? 284f : row == 1 ? 463f : 645f;
        return y + 3f*Math.min(trim,0f) + (row+.5f)*(extra + 1.5f*Math.abs(trim));
    }

    float rise(int row, float extra) {
        return centerY(row,extra) - centerY(0,extra);
    }

    int visibleRows(float height, float extra) {
        for (int row=2; row>0; row--) {
            if (height >= centerY(row,extra)+58f+.22f*extra) return row+1;
        }
        return 1;
    }

    // Reject gutters, both T9 rails and the bottom row. Values are locations,
    // not characters. Ten slots per row also covers the longest QWERTY row.
    int slot(float x, float y, float extra) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(extra)
                || extra < -21f || extra > 33f) return -1;
        for (int row=0; row<3; row++) {
            if (Math.abs(y-centerY(row,extra)) > (this == T9 ? 76f : 68f)) continue;
            int col = Math.round((x-centerX(row,0)) / (this == T9 ? 266f : 126f));
            if (col < 0 || col >= columns(row)) return -1;
            if (Math.abs(x-centerX(row,col)) > (this == T9 ? 121f : 55f)) return -1;
            return 10*row+col;
        }
        return -1;
    }
}
