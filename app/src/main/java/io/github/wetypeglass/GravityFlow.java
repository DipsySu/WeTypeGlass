package io.github.wetypeglass;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;

/** One visible glass surface. Sensor callbacks and rendering run on the UI thread. */
final class GravityFlow implements SensorEventListener, DisplayManager.DisplayListener, Runnable {
    interface Frame { void draw(float x, float y); }

    private static final int FRAME_MS = 42; // cap gradient updates at 24 Hz
    private final View view;
    private final Frame frame;
    private final TiltFilter filter = new TiltFilter();
    private final Runnable begin = this::register;
    private SensorManager manager;
    private DisplayManager displays;
    private int displayId;
    private boolean starting, pending;
    private long nextFrame;
    private int rotation;

    GravityFlow(View view, Frame frame) {
        this.view = view;
        this.frame = frame;
    }

    void start() {
        if (displays != null || starting || !view.isShown()) return;
        // The IME can briefly display its previous profile while the editor's
        // tone and the latest preferences arrive. Let that first layout settle.
        starting = view.postDelayed(begin, 120);
    }

    private void register() {
        starting = false;
        if (!view.isShown() || view.getWindowVisibility() != View.VISIBLE) return;
        try {
            Display display = view.getDisplay();
            if (display == null) return;
            displayId = display.getDisplayId();
            displays = view.getContext().getSystemService(DisplayManager.class);
            if (displays == null) return;
            displays.registerDisplayListener(this,view.getHandler());
            onDisplayChanged(displayId);
        } catch (RuntimeException ignored) { stop(); }
    }

    // Some IMEs stay shown while the display enters always-on mode. Suspend
    // the accelerometer until this display returns, without a polling timer.
    @Override public void onDisplayChanged(int id) {
        if (displays == null || id != displayId) return;
        try {
            Display display = view.getDisplay();
            if (display == null || display.getDisplayId() != id) { stop(); return; }
            if (display.getState() != Display.STATE_ON) { pauseSensor(); return; }
            if (!view.isShown() || view.getWindowVisibility() != View.VISIBLE) { stop(); return; }
            if (manager != null) return;
            SensorManager sm = view.getContext().getSystemService(SensorManager.class);
            Sensor sensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            rotation = display.getRotation();
            if (sensor != null && sm.registerListener(this, sensor, 50_000, 0)) manager = sm;
            else stop();
        } catch (RuntimeException ignored) { stop(); }
    }

    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayRemoved(int id) { if (id == displayId) stop(); }

    // Only the timing of a visible preview matters. Keep the sensor's clock
    // so a delayed batch cannot move the sheet underneath a fresh press.
    void typing() {
        if (manager == null && !starting) return;
        if (pending) view.removeCallbacks(this);
        pending = false;
        filter.typing(SystemClock.elapsedRealtimeNanos());
    }

    void stop() {
        if (starting) view.removeCallbacks(begin);
        starting = false;
        DisplayManager active = displays;
        displays = null;
        if (active != null) {
            try { active.unregisterDisplayListener(this); } catch (RuntimeException ignored) {}
        }
        pauseSensor();
    }

    private void pauseSensor() {
        SensorManager sm = manager;
        manager = null;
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
