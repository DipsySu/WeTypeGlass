package com.tencent.wetype.plugin.hld.keyboard.selfdraw;
public class j {
    public android.graphics.Rect r=new android.graphics.Rect();
    public android.graphics.Rect t(){return r;}
    public String skin="normal";
    public String c0(){return skin;}
    public void t1(String s){skin=s; de.robv.android.xposed.XposedBridge.afterPaint(this);}
}
