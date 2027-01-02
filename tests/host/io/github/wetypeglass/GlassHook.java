package io.github.wetypeglass;

final class GlassHook {
    static void warn(String message, Throwable error) { throw new AssertionError(message, error); }
}
