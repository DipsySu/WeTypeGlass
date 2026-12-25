package io.github.wetypeglass;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;

/** One visible glass surface. Sensor callbacks and rendering run on the UI thread. */
final class GravityFlow implements SensorEventListener, Runnable {
    interface Frame { void draw(float x, float y); }

    private static final int FRAME_MS = 42; // cap gradient updates at 24 Hz
    private final View view;
    private final Frame frame;
    private final TiltFilter filter = new TiltFilter();
    private final Runnable begin = this::register;
    private SensorManager manager;
    private boolean starting, pending;
    private long nextFrame;
    private int rotation;

    GravityFlow(View view, Frame frame) {
        this.view = view;
        this.frame = frame;
    }

    void start() {
        if (manager != null || starting || !view.isShown()) return;
        // The IME can briefly display its previous profile while the editor's
        // tone and the latest preferences arrive. Let that first layout settle.
        starting = view.postDelayed(begin, 120);
    }

    private void register() {
        starting = false;
        if (!view.isShown() || view.getWindowVisibility() != View.VISIBLE) return;
        try {
            Display display = view.getDisplay();
            SensorManager sm = view.getContext().getSystemService(SensorManager.class);
            if (display == null || sm == null) return;
            Sensor sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            rotation = display.getRotation();
            if (sensor != null && sm.registerListener(this, sensor, 50_000, 0)) manager = sm;
        } catch (RuntimeException ignored) { /* Keep the static gradient. */ }
    }

    void stop() {
        SensorManager sm = manager;
        manager = null;
        if (starting) view.removeCallbacks(begin);
        starting = false;
        if (pending) view.removeCallbacks(this);
        pending = false;
        nextFrame = 0;
        filter.reset();
        if (sm != null) {
            try { sm.unregisterListener(this); } catch (RuntimeException ignored) {}
        }
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (manager == null) return;
        if (!view.isShown() || view.getWindowVisibility() != View.VISIBLE) { stop(); return; }
        float[] a = event.values;
        filter.sample(event.timestamp, a[0], a[1], a[2], rotation);
        // Coalesce fast deliveries. There is no recurring animation callback.
        if (pending || !filter.changed()) return;
        long delay = nextFrame - SystemClock.uptimeMillis();
        if (delay <= 0) run();
        else pending = view.postDelayed(this, delay);
    }

    @Override public void run() {
        pending = false;
        if (manager == null || !filter.changed()) return;
        nextFrame = SystemClock.uptimeMillis() + FRAME_MS;
        filter.commit();
        frame.draw(filter.x(), filter.y());
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
