package android.os;

import java.util.concurrent.ConcurrentLinkedQueue;

public class Handler {
    private static final ConcurrentLinkedQueue<Runnable> main = new ConcurrentLinkedQueue<>();
    public Handler(Looper looper) {}
    public boolean post(Runnable task) { return main.add(task); }
    public static void drain() {
        for (Runnable task; (task = main.poll()) != null;) task.run();
    }
}
