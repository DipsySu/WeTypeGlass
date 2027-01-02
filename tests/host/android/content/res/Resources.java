package android.content.res;

public class Resources {
    public static final int PAGES = 1, STRIP = 2;

    public int getIdentifier(String name, String type, String pkg) {
        if (!"id".equals(type) || !"com.tencent.wetype".equals(pkg)) return 0;
        return switch (name) {
            case "rl" -> PAGES;
            case "lg" -> STRIP;
            default -> 0;
        };
    }
}
