package io.github.wetypeglass;

final class ModuleIdentity {
    static final String AUTHORITY = System.getProperty("test.authority");
    static final String PACKAGE = AUTHORITY == null ? "io.github.wetypeglass" : AUTHORITY.replaceFirst("[.]style$", "");
    static final String ACTION_THEME_CHANGED = PACKAGE + ".ACTION_THEME_CHANGED";
    static final int VERSION_CODE = 15;
}
