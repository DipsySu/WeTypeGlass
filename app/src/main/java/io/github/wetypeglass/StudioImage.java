package io.github.wetypeglass;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** System document picker and disposable two-profile preview. No image or URI is saved. */
final class StudioImage {
    static final int PICK = 403;
    private static final ExecutorService WORK = ImageReads.workers();
    private static final int TIMEOUT_MS = 15_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> {
        close();
        message("读取图片超时，请换一张本机图片再试");
    };
    private final Activity host;
    private final StudioState state;
    private final Supplier<StudioUi> palette;
    private final Consumer<ThemeSettings> apply;
    private StudioUi.Picker sheet;
    private CancellationSignal pending;
    private ImageDraft active;

    StudioImage(Activity host, StudioState state, Supplier<StudioUi> palette, Consumer<ThemeSettings> apply) {
        this.host = host;
        this.state = state;
        this.palette = palette;
        this.apply = apply;
    }

    void open() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try { host.startActivityForResult(pick,PICK); }
        catch (RuntimeException unavailable) { message("无法打开系统图片选择器"); }
    }

    void result(int result, Intent data) {
        close();
        if (result != Activity.RESULT_OK || data == null) return;
        Uri source = data.getData();
        String authority = source == null ? null : source.getAuthority();
        if (authority == null || authority.isEmpty() || authority.contains("@")
                || !ContentResolver.SCHEME_CONTENT.equals(source.getScheme())
                || ModuleIdentity.AUTHORITY.equals(authority)
                || (host.getPackageName()+".share").equals(authority)) {
            message("请通过系统选择器选择本机图片");
            return;
        }
        StudioUi ui = palette.get();
        sheet = ui.new Picker("从图片取色");
        sheet.note("正在本机提取配色…");
        CancellationSignal signal = new CancellationSignal();
        pending = signal;
        sheet.setOnDismissListener(dialog -> {
            if (sheet == dialog) sheet = null;
            if (pending == signal) {
                main.removeCallbacks(timeout);
                pending = null;
                signal.cancel();
            }
        });
        sheet.show();
        ContentResolver files = host.getApplicationContext().getContentResolver();
        WeakReference<StudioImage> owner = new WeakReference<>(this);
        try {
            WORK.execute(() -> read(files,source,signal,owner));
            main.postDelayed(timeout,TIMEOUT_MS);
        } catch (RejectedExecutionException busy) {
            close();
            message("之前的图片仍在读取，请稍后重试");
        }
    }

    private static void read(ContentResolver files, Uri source, CancellationSignal signal,
                             WeakReference<StudioImage> owner) {
        ImagePalette colors;
        try {
            colors = ImageSampler.read(files,source,signal);
        } catch (ImageSampler.DocumentTooLarge oversized) {
            deliver(owner,signal,null,"图片不能超过 48 MiB");
            return;
        } catch (ImageSampler.UnsupportedHeader header) {
            deliver(owner,signal,null,header.animated
                    ? "不支持动图，请选静态图" : "尺寸过大，请先缩小图片");
            return;
        } catch (IOException | RuntimeException | OutOfMemoryError failure) {
            deliver(owner,signal,null,"无法读取，请换一张本机图片");
            return;
        }
        deliver(owner,signal,colors,"颜色太少，请换一张彩色图片");
    }

    private static void deliver(WeakReference<StudioImage> owner, CancellationSignal signal,
                                ImagePalette colors, String error) {
        if (signal.isCanceled()) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            StudioImage target = owner.get();
            if (target == null || target.pending != signal || target.sheet == null || !target.sheet.isShowing()
                    || target.host.isDestroyed() || target.host.isFinishing()) return;
            target.main.removeCallbacks(target.timeout);
            target.pending = null;
            target.sheet.dismiss();
            if (colors == null) target.message(error);
            else target.preview(ImageDraft.fromPhoto(target.state.theme,colors,target.state.light));
        });
    }

    // Configuration changes retain the two palettes, never the activity,
    // decoded pixels, a file descriptor or the selected document's address.
    ImageDraft previewDraft() {
        return sheet != null && sheet.isShowing() ? active : null;
    }

    void preview(ImageDraft draft) {
        active = draft;
        StudioUi ui = palette.get();
        StudioUi.Picker preview = ui.new Picker("图片配色");
        sheet = preview;
        preview.setOnDismissListener(dialog -> {
            if (sheet == dialog) {
                active = null;
                sheet = null;
            }
        });
        KeyboardPreview sample = new KeyboardPreview(host);
        sample.setExpanded(true);
        sample.setPressEnabled(draft.result().press);
        sample.setBackspaceIcon(StyleProvider.backspaceIcon(host));
        LinearLayout edits = ui.column();
        preview.editor(sample,edits);
        controls(ui,edits,draft,sample);
        preview.note("两套键盘共用所选风格。只保存配色，可撤销。");
        preview.primary("应用两套配色",() -> {
            if (sheet != preview || !preview.isShowing()) return;
            preview.dismiss();
            StudioPalette.rememberBoth(host,draft.result());
            apply.accept(draft.result());
        });
        preview.show();
    }

    private void controls(StudioUi ui, LinearLayout edits, ImageDraft draft, KeyboardPreview sample) {
        edits.removeAllViews();
        LinearLayout.LayoutParams styleRow = ui.full(WRAP_CONTENT);
        styleRow.bottomMargin = ui.dp(6);
        edits.addView(ui.segments(new String[]{"保留原调","雾光双色"},draft.preserving() ? 0 : 1,index -> {
            boolean preserve = index == 0;
            if (preserve == draft.preserving()) return;
            draft.preserve(preserve);
            controls(ui,edits,draft,sample);
        }).view,styleRow);
        edits.addView(ui.segments(new String[]{"浅色","深色"},draft.light() ? 0 : 1,index -> {
            boolean light = index == 0;
            if (light == draft.light()) return;
            draft.select(light);
            controls(ui,edits,draft,sample);
        }).view,ui.full(WRAP_CONTENT));
        Runnable refresh = () -> {
            sample.discardDraft();
            sample.update(draft.current().atHour(DayCycle.localHour()).withGravity(false),draft.light());
        };
        refresh.run();
        PhotoTone photo = draft.current().photo;
        ui.slider(edits,"起始色",0,359,draft.current().hue1,"°",true,photo==null ? null : photo.hueTrack(true),x -> {
            draft.adjust(x,draft.current().hue2,draft.current().strength);
            refresh.run();
        },() -> {});
        ui.slider(edits,"结束色",0,359,draft.current().hue2,"°",true,photo==null ? null : photo.hueTrack(false),x -> {
            draft.adjust(draft.current().hue1,x,draft.current().strength);
            refresh.run();
        },() -> {});
        ui.slider(edits,"渐变强度",0,100,draft.current().strength,"%",true,x -> {
            draft.adjust(draft.current().hue1,draft.current().hue2,x);
            refresh.run();
        },() -> {});
    }

    void close() {
        main.removeCallbacks(timeout);
        active = null;
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
        if (sheet != null) sheet.dismiss();
        sheet = null;
    }

    private void message(String text) { Toast.makeText(host,text,Toast.LENGTH_SHORT).show(); }
}
