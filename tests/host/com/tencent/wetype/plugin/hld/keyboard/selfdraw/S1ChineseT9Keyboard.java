package com.tencent.wetype.plugin.hld.keyboard.selfdraw;

public class S1ChineseT9Keyboard extends android.view.View {
    public final j[] grid = new j[9];
    public int lookups;

    public S1ChineseT9Keyboard() {
        y = 188;
        h = 740;
        for (int i=0; i<grid.length; i++) {
            j face = grid[i] = new j();
            face.r.x = 370 + i%3*266;
            face.r.y = new int[]{96,275,457}[i/3];
            face.r.w = 247;
            face.r.h = 164;
        }
    }

    public j u1(String id, boolean alternate) {
        if (alternate || !id.matches("S1_key_[1-9]")) throw new AssertionError("unrelated lookup");
        lookups++;
        return grid[id.charAt(id.length()-1)-'1'];
    }
}
