package io.github.wetypeglass;

import android.content.Context;

/** 主设置页向各标签页暴露的受控交互接口。 */
interface StudioHost {
    Context context();
    StudioUi ui();
    StudioState state();
    boolean narrow();
    int previewHour();
    boolean hasLightDraft();
    boolean fineGlass();
    void setFineGlass(boolean open);
    boolean fineColor();
    void setFineColor(boolean open);
    void onApplyCurated(CuratedThemes.Theme item);
    void onImportTheme();
    void onShareCurrent();
    GlassStyle customStyle();
    void onEditGradient();
    void onPickImage();
    void onPickRecent(RecentColors.Pick pick);
    void onGradientSelected(int id, int hue1, int hue2, boolean commit);
    void onDialChanged(StudioState.Dial dial, int value, boolean recolor);
    void onStyleMutated(boolean recolor, boolean updateProfiles);
    boolean backspaceIcon();
    boolean keyCat();
    void onPreviewLayoutChanged(CatLayout layout);
    void onKeyCatToggled(boolean enabled);
    void onPressToggled(boolean enabled);
    void onBackspaceIconToggled(boolean enabled);
    void onBackdropChanged(int backdrop);
    void onPlaceLight(boolean reset);
    void onCommit();
    void onScrollHint(int deltaDp);
    void discardDraft();
}
