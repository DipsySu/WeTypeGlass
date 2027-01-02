package com.tencent.wetype.plugin.hld.keyboard.selfdraw;
public class S2ChineseQwertyKeyboard extends android.view.View {
    public int lookups;
    public j active;
    public j u1(String code,boolean b) {lookups++; return "delete".equals(code)?active:null;}
}
