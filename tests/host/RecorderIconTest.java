package io.github.wetypeglass;

import android.content.Context;
import android.content.res.Resources;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import com.airbnb.lottie.K;
import com.airbnb.lottie.j;
import com.airbnb.lottie.t;
import com.tencent.wetype.plugin.hld.voicerecorder.X1;
import de.robv.android.xposed.XposedBridge;

/** Exercise the real reflective hook against a changing settings grid. */
public final class RecorderIconTest {
    private static final int ITEM = 31, DAY = 41, NIGHT = 42, RECORDING = 43, TOOLBAR = 44;
    private final RecorderIcon recorder = new RecorderIcon();
    private final j light = new j(), dark = new j();
    private final X1 target = new X1();
    private final FrameLayout row = new FrameLayout(), grid = new FrameLayout();
    private int cellId = ITEM, dayId = DAY, nightId = NIGHT;
    private final FrameLayout cell = new FrameLayout() {
        @Override public int getId() { return cellId; }
    };
    private final Resources resources = new Resources() {
        @Override public int getIdentifier(String name, String type, String pkg) {
            if (!"com.tencent.wetype".equals(pkg)) return 0;
            if ("id".equals(type) && "a4r".equals(name)) return ITEM;
            if ("raw".equals(type) && "icon_panel_recording_light".equals(name)) return dayId;
            if ("raw".equals(type) && "icon_panel_recording_dark".equals(name)) return nightId;
            return super.getIdentifier(name,type,pkg);
        }
    };
    private final FrameLayout pages = new FrameLayout() {
        @Override public Resources getResources() { return resources; }
    };

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    RecorderIconTest() {
        check(XposedBridge.constructor == null, "leaked request hook");
        XposedBridge.available = true;
        t.tasks.clear();
        t.loads = 0;
        pages.children(grid);
        grid.children(new View(),cell);
        cell.children(row);
        target.view = new ImageView();
        row.children(target.view);
        install(new K());
    }

    private void install(K icon) {
        target.drawable = icon;
        target.view.setImageDrawable(icon);
    }

    private void request(int id) { new X1.c(target,id,null); }

    private void ready() {
        check(XposedBridge.constructor != null && t.tasks.containsKey(DAY)
                && t.tasks.containsKey(NIGHT), "request or resource lookup failed");
        t.tasks.get(DAY).result = new t.Result(light);
        t.tasks.get(NIGHT).result = new t.Result(dark);
    }

    private void reuseAndReorder() {
        recorder.start(pages);
        recorder.start(pages);
        ready();
        ImageView view = target.view;
        K original = target.drawable;
        request(DAY);
        request(DAY);
        request(NIGHT);
        check(original.composition == light && original.writes == 1 && view.getDrawable() == original
                && original.getCallback() == view, "replaced a live drawable or its composition");
        check(t.tasks.get(NIGHT).peeks == 0, "peeked at an unrelated composition");
        grid.children(cell,new View(),new View());
        install(new K());
        request(NIGHT);
        check(target.drawable.composition == dark && target.drawable.writes == 1
                && target.view == view && view.getDrawable() == target.drawable, "reordered dark request");
        target.drawable.composition = null;
        request(DAY);
        check(target.drawable.composition == light && target.drawable.writes == 2
                && t.loads == 2, "reused control failed or loaded again");
        recorder.stop();
        recorder.stop();
        install(new K());
        request(NIGHT);
        check(XposedBridge.constructor == null && target.drawable.writes == 0, "request survived stop");
    }

    private void pending() {
        recorder.start(pages);
        request(DAY);
        t.tasks.get(DAY).result = new t.Result(null);
        request(DAY);
        check(target.drawable.writes == 0 && t.tasks.get(DAY).peeks == 2 && t.loads == 2,
                "pending or failed resource forced a replacement or retry");
        ready();
        request(DAY);
        check(target.drawable.composition == light && target.drawable.writes == 1, "late composition lost");
        recorder.stop();
    }

    private void reject(String scenario) throws InterruptedException {
        recorder.start(pages);
        ready();
        int id = DAY;
        switch (scenario) {
            case "recording" -> id = RECORDING;
            case "toolbar" -> id = TOOLBAR;
            case "other" -> id = 99;
            case "callback" -> target.drawable.setCallback(new ImageView());
            case "recycled" -> {
                target.view.setImageDrawable(new K());
                target.drawable.setCallback(target.view);
            }
            case "detached" -> target.view.attached = false;
            case "no-row" -> row.children();
            case "no-cell" -> cell.children();
            case "wrong-cell" -> cellId++;
            case "other-pages" -> {
                pages.children();
                new FrameLayout().children(grid);
            }
            case "subclass" -> {
                target.view = new ImageView() {};
                row.children(target.view);
                target.view.setImageDrawable(target.drawable);
            }
            case "width" -> install(new K() { @Override public int getIntrinsicWidth() { return 1; } });
            case "height" -> install(new K() { @Override public int getIntrinsicHeight() { return 1; } });
            case "missing-view" -> target.view = null;
            case "missing-icon" -> target.drawable = null;
            case "worker", "failed" -> {}
            default -> throw new AssertionError(scenario);
        }
        if (scenario.equals("worker")) {
            Thread worker = new Thread(() -> request(DAY));
            worker.start();
            worker.join();
        } else if (scenario.equals("failed")) {
            XposedBridge.afterConstructor(X1.c.class,true,target,DAY,null);
        } else request(id);
        check(XposedBridge.constructor != null && t.tasks.get(DAY).peeks == 0
                && t.tasks.get(NIGHT).peeks == 0 && (target.drawable == null || target.drawable.writes == 0),
                "unexpected bind or shutdown: " + scenario);
        recorder.stop();
    }

    private void fallback() {
        recorder.start(new FrameLayout());
        nightId = DAY;
        recorder.start(pages);
        nightId = NIGHT;
        dayId = 0;
        recorder.start(pages);
        dayId = DAY;
        recorder.start(new FrameLayout() {
            @Override public Resources getResources() { return resources; }
            @Override public Context getContext() { throw new IllegalStateException("no host"); }
        });
        check(XposedBridge.constructor == null && t.loads == 0, "unsupported host started decoding");
        XposedBridge.available = false;
        recorder.start(pages);
        request(DAY);
        check(XposedBridge.constructor == null && target.drawable.writes == 0, "hook unavailable");
        XposedBridge.available = true;
        recorder.start(pages);
        ready();
        install(new K() {
            @Override public boolean s0(j value) { throw new IllegalStateException("host changed"); }
        });
        request(DAY);
        check(XposedBridge.constructor == null, "failed composition left a hook behind");
        install(new K());
        recorder.start(pages);
        request(NIGHT);
        check(target.drawable.composition == dark, "could not restart after a failed callback");
        recorder.stop();
    }

    private void panelLifetime() {
        View root = new View();
        root.pages = pages;
        ToolPanel panel = new ToolPanel(() -> {});
        panel.start(root);
        ready();
        request(DAY);
        check(target.drawable.composition == light, "panel did not enable recorder");
        panel.stop();
        check(XposedBridge.constructor == null && root.tree.draw == null, "panel left observers behind");
    }

    public static void main(String[] args) throws InterruptedException {
        Looper.getMainLooper();
        new RecorderIconTest().reuseAndReorder();
        new RecorderIconTest().pending();
        for (String scenario : new String[]{"recording","toolbar","other","callback","recycled",
                "detached","no-row","no-cell","wrong-cell","other-pages","subclass","width","height",
                "missing-view","missing-icon","worker","failed"}) new RecorderIconTest().reject(scenario);
        new RecorderIconTest().fallback();
        new RecorderIconTest().panelLifetime();
    }
}
