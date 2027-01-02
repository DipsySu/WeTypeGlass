package io.github.wetypeglass;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RenderNode;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.ThemeShareProvider.THEME;

/** 主题导入、导出与分享图生成调度器。 */
final class StudioExchange {
    private static final int IMPORT = 401;
    private static final int SAVE = 402;
    private static final String PNG = "image/png";
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private final Activity host;
    private final Consumer<ThemeSettings> apply;
    private final Supplier<StudioUi> palette;
    private Uri pending;

    StudioExchange(Activity host, Consumer<ThemeSettings> apply, Supplier<StudioUi> palette, Bundle saved) {
        this.host = host;
        this.apply = apply;
        this.palette = palette;
        if (saved != null) pending = saved.getParcelable("export", Uri.class);
    }

    void saveState(Bundle state) {
        if (pending != null) state.putParcelable("export", pending);
    }

    void open() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try {
            host.startActivityForResult(pick, IMPORT);
        } catch (RuntimeException missing) {
            message("无法打开系统文件选择器");
        }
    }

    void result(int request, int result, Intent data) {
        if (request != IMPORT && request != SAVE) return;
        Uri source = pending;
        pending = null;
        if (result != Activity.RESULT_OK || data == null) return;
        Uri target = data.getData();
        if (target == null || !ContentResolver.SCHEME_CONTENT.equals(target.getScheme())
                || (host.getPackageName() + ".share").equals(target.getAuthority())
                || ModuleIdentity.AUTHORITY.equals(target.getAuthority())) {
            message("请在文件选择器中选取文档");
            return;
        }
        ContentResolver files = host.getContentResolver();
        if (request == IMPORT) {
            run(() -> {
                try (InputStream in = files.openInputStream(target)) {
                    return ThemeFile.decode(in);
                }
            }, theme -> preview(theme.name(), theme.settings(), true),
                    "无法导入，请选择有效的雾光 .wtg 主题文件");
        } else if (source != null) {
            run(() -> {
                try (InputStream in = files.openInputStream(source)) {
                    if (in == null) throw new IOException();
                    try (OutputStream out = files.openOutputStream(target, "wt")) {
                        if (out == null) throw new IOException();
                        byte[] bytes = new byte[8192];
                        int n;
                        while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
                    }
                }
                return "已保存到所选位置";
            }, this::message, "保存失败，请重新选择位置");
        }
    }

    void share(String name, ThemeSettings theme) {
        preview(name, theme, false);
    }

    private void preview(String name, ThemeSettings theme, boolean importing) {
        StudioUi ui = palette.get();
        StudioUi.Picker sheet = ui.new Picker(importing ? "导入预览" : "分享主题");
        sheet.body.addView(ui.bold(name, 19, ui.ink), ui.full(WRAP_CONTENT));
        sheet.note(StudioState.MODES[theme.mode] + "  ·  按压反馈" + (theme.press ? "开启" : "关闭"));
        KeyboardPreview sample = new KeyboardPreview(host);
        sample.setExpanded(true);
        sample.setShowChrome(false);
        sample.setPressEnabled(theme.press);
        sheet.body.addView(sample, ui.full(WRAP_CONTENT));
        LinearLayout switcher = ui.row();
        Runnable[] update = new Runnable[2];
        for (int i = 0; i < 2; i++) {
            int position = i;
            boolean light = i == 0;
            TextView button = ui.action(light ? "浅色" : "深色", 14, ui.muted, () -> update[position].run());
            switcher.addView(button, ui.flex(44));
            update[i] = () -> {
                sample.discardDraft();
                sample.update(theme.forLight(light).atHour(DayCycle.localHour()).withGravity(false), light);
                for (int j = 0; j < 2; j++) {
                    TextView choice = (TextView) switcher.getChildAt(j);
                    choice.setSelected(j == position);
                    choice.setTextColor(j == position ? ui.sea : ui.muted);
                    choice.setBackground(j == position ? ui.shape(ui.soft, 14) : null);
                }
            };
        }
        update[ui.light ? 0 : 1].run();
        ui.pad(switcher, 0, 10, 0, 12);
        sheet.body.addView(switcher, ui.full(WRAP_CONTENT));
        if (importing) {
            sheet.note("应用会替换浅深两套外观和动效，可撤销。仅收藏会保留当前键盘。");
            sheet.primary("应用主题", () -> {
                sheet.dismiss();
                apply.accept(theme);
                message("已应用「" + name + "」");
            });
            sheet.body.addView(ui.action("仅收藏", 15, ui.sea, () -> {
                sheet.dismiss();
                new StudioLibrary(host, ui, theme, ui.light, apply, this::share).nameImported(name);
            }), ui.full(50));
        } else {
            sheet.note(ThemeRamps.hasPhoto(theme)
                    ? "原调配色使用 WeTypeGlass/3，需支持原调的雾光版本导入。文件不含图片。"
                    : ThemeRamps.present(theme)
                    ? "多色渐变使用 WeTypeGlass/2，需支持多色渐变的雾光版本导入。"
                    : "主题文件默认使用 JSON v2，包含名称、浅深两套外观和动效。分享给旧版用户时可另存为兼容文件。");
            sheet.primary("分享主题文件", () -> stageTheme(sheet, name, theme, true));
            sheet.body.addView(ui.action("保存 .wtg 文件", 15, ui.sea,
                    () -> stageTheme(sheet, name, theme, false)), ui.full(50));
            if (!ThemeRamps.present(theme)) {
                sheet.body.addView(ui.action("另存为旧版兼容文件（v1）", 15, ui.sea,
                        () -> stageTheme(sheet, name, theme, false, true)), ui.full(50));
            }
            TextView poster = ui.text("生成分享图", 15, ui.ink);
            poster.setGravity(Gravity.CENTER);
            ui.wire(poster, () -> makePoster(sheet, poster, name, theme));
            sheet.body.addView(poster, ui.full(50));
        }
        sheet.show();
    }

    private void stageTheme(StudioUi.Picker sheet, String name, ThemeSettings theme, boolean send) {
        stageTheme(sheet, name, theme, send, false);
    }

    private void stageTheme(StudioUi.Picker sheet, String name, ThemeSettings theme, boolean send, boolean legacy) {
        String file = ThemeFile.fileName(name);
        run(() -> ThemeShareProvider.stage(host, file,
                legacy ? ThemeFile.encodeV1(name, theme) : ThemeFile.encode(name, theme)), uri -> {
            if (!sheet.isShowing()) return;
            if (send) send(uri, THEME);
            else save(uri, file, THEME);
        }, "无法导出，请检查主题名称");
    }

    private void makePoster(StudioUi.Picker parent, TextView button, String name, ThemeSettings theme) {
        button.setEnabled(false);
        button.setText("正在生成…");
        Runnable reset = () -> {
            button.setEnabled(true);
            button.setText("生成分享图");
        };
        String file = ThemeFile.fileName(name).replace(".wtg", ".png");
        RenderNode light;
        RenderNode dark;
        try {
            // 为本次分享图创建独立材质实例，避免污染主预览的 uniform 状态。
            GlassMaterial dedicated = new GlassMaterial();
            light = ThemeSnapshots.record(host, theme, true, dedicated);
            dark = ThemeSnapshots.record(host, theme, false, dedicated);
        } catch (RuntimeException unavailable) {
            reset.run();
            message("无法生成分享图");
            return;
        }
        run(() -> {
            Bitmap a = ThemeSnapshots.render(light);
            try {
                Bitmap b = ThemeSnapshots.render(dark);
                try {
                    Bitmap card = ThemePoster.render(name, theme, a, b);
                    try (ByteArrayOutputStream encoded = new ByteArrayOutputStream()) {
                        if (!card.compress(Bitmap.CompressFormat.PNG, 100, encoded)) throw new IOException();
                        Uri uri = ThemeShareProvider.stage(host, file, encoded.toByteArray());
                        return new Poster(uri, card);
                    }
                } finally {
                    b.recycle();
                }
            } finally {
                a.recycle();
            }
        }, card -> {
            if (!parent.isShowing()) {
                card.image().recycle();
                return;
            }
            StudioUi ui = palette.get();
            StudioUi.Picker sheet = ui.new Picker("分享图");
            ImageView image = new ImageView(host);
            image.setImageBitmap(card.image());
            sheet.setOnDismissListener(ignored -> image.setImageDrawable(null));
            image.setContentDescription(name + "，浅色与深色键盘分享图");
            image.setAdjustViewBounds(true);
            image.setMaxHeight(Math.round(host.getResources().getDisplayMetrics().heightPixels * .58f));
            sheet.body.addView(image, ui.full(WRAP_CONTENT));
            sheet.primary("分享图片", () -> send(card.uri(), PNG));
            sheet.body.addView(ui.action("保存图片", 15, ui.sea, () -> save(card.uri(), file, PNG)), ui.full(50));
            sheet.show();
        }, "无法生成分享图，可直接导出主题文件", reset);
    }

    private record Poster(Uri uri, Bitmap image) {}

    private void send(Uri uri, String type) {
        Intent share = new Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        share.setClipData(ClipData.newRawUri("雾光主题", uri));
        try {
            host.startActivity(Intent.createChooser(share, "分享主题"));
        } catch (RuntimeException unavailable) {
            message("无法打开分享面板，请尝试保存文件");
        }
    }

    private void save(Uri uri, String file, String type) {
        pending = uri;
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type)
                .putExtra(Intent.EXTRA_TITLE, file)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try {
            host.startActivityForResult(create, SAVE);
        } catch (RuntimeException unavailable) {
            pending = null;
            message("无法打开保存面板");
        }
    }

    private interface Work<T> {
        T run() throws IOException;
    }

    private <T> void run(Work<T> task, Consumer<T> done, String error) {
        run(task, done, error, () -> {});
    }

    private <T> void run(Work<T> task, Consumer<T> done, String error, Runnable finish) {
        WORK.execute(() -> {
            try {
                T result = task.run();
                host.runOnUiThread(() -> {
                    if (host.isDestroyed() || host.isFinishing()) {
                        if (result instanceof Poster poster) poster.image().recycle();
                        return;
                    }
                    finish.run();
                    done.accept(result);
                });
            } catch (ThemeFormatException formatError) {
                String msg = formatError.reason == ThemeFormatException.Reason.UNSUPPORTED_VERSION
                        ? "此主题由更新版本的雾光导出，请先升级雾光"
                        : error;
                host.runOnUiThread(() -> {
                    if (host.isDestroyed() || host.isFinishing()) return;
                    finish.run();
                    message(msg);
                });
            } catch (IOException | RuntimeException failure) {
                host.runOnUiThread(() -> {
                    if (host.isDestroyed() || host.isFinishing()) return;
                    finish.run();
                    message(error);
                });
            }
        });
    }

    private void message(String text) {
        Toast.makeText(host, text, Toast.LENGTH_SHORT).show();
    }
}
