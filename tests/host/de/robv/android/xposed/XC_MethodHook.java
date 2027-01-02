package de.robv.android.xposed;
public class XC_MethodHook {
    public static class Unhook {public void unhook(){}}
    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        public boolean failed;
        public boolean hasThrowable() { return failed; }
    }
    protected void afterHookedMethod(MethodHookParam p){}
}
