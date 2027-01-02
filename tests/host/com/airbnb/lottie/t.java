package com.airbnb.lottie;

import android.content.Context;
import java.util.HashMap;
import java.util.Map;

/** A task may be pending, failed (no composition), or ready. No worker thread. */
public final class t {
    public static final Map<Integer,Task> tasks = new HashMap<>();
    public static int loads;

    public static Task u(Context context, int resource) {
        loads++;
        return tasks.computeIfAbsent(resource, id -> new Task());
    }

    public static final class Task {
        public Result result;
        public int peeks;
        public Result e() { peeks++; return result; }
    }

    public record Result(j b) {}
}
