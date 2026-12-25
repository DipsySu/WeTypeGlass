<div align="center">

<img src="./icon.png" width="96" alt="微信键盘·雾光图标">

# 微信键盘·雾光

**给微信输入法的默认皮肤换上磨砂玻璃键帽**

![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white) ![LSPosed 模块](https://img.shields.io/badge/LSPosed-%E6%A8%A1%E5%9D%97-4F8EF7) ![作用域仅微信输入法](https://img.shields.io/badge/%E4%BD%9C%E7%94%A8%E5%9F%9F-%E4%BB%85%E5%BE%AE%E4%BF%A1%E8%BE%93%E5%85%A5%E6%B3%95-07C160) ![适用于默认皮肤](https://img.shields.io/badge/%E7%9A%AE%E8%82%A4-%E9%BB%98%E8%AE%A4%E7%9A%AE%E8%82%A4-8A8F98)

</div>

雾光为微信输入法的默认皮肤加上磨砂底板、圆角键帽和柔和的边缘高光，内置七款键盘渐变配色。键位、触摸范围、拼音联想和候选排序都沿用微信输入法的设置。

<div align="center">
<table>
  <tr>
    <td align="center"><img src="../docs/images/light-green.png" width="380" alt="浅色键盘与绿色首选词"></td>
    <td align="center"><img src="../docs/images/dark-orange.png" width="380" alt="深色玻璃键帽与橙色首选词"></td>
  </tr>
  <tr>
    <td align="center"><sub>跟随浅色应用 · 微信绿</sub></td>
    <td align="center"><sub>固定深色 · 琥珀橙</sub></td>
  </tr>
</table>
<sub>两张截图来自同一个系统设置搜索框。左图使用默认设置，右图调大了键帽圆角和边缘高光。</sub>
</div>

## 配色方案

七款渐变会铺在候选栏和键盘底板下，每款都有深色和浅色两套，随应用自动切换。

<div align="center">
<img src="../docs/images/palette.jpg" width="880" alt="雾光、香槟、抹茶、东京夜、加州霞、冰川、紫藤七款渐变的深色与浅色键盘">
<br>
<sub>键盘均为真机截图，渐变强度为默认的 75%。背景为生成的装饰图。</sub>
</div>

## 功能

<table>
  <tr><td nowrap>🧊 <b>磨砂玻璃</b></td><td>磨砂底板、圆角键帽和边缘高光，透光度和模糊半径都可以调。</td></tr>
  <tr><td nowrap>🌗 <b>深浅色</b></td><td>默认跟随应用，也可以固定浅色或深色。</td></tr>
  <tr><td nowrap>🌈 <b>键盘渐变</b></td><td>雾光、香槟、抹茶、东京夜、加州霞、冰川、紫藤，强度可调，深浅色各有一套。</td></tr>
  <tr><td nowrap>🎨 <b>首选词配色</b></td><td>微信绿、湖蓝、靛蓝、鸢尾紫、玫瑰粉、琥珀橙。</td></tr>
  <tr><td nowrap>⌨️ <b>不改输入</b></td><td>键位、触摸范围、拼音联想和候选排序都沿用微信输入法的设置。</td></tr>
</table>

## 安装与启用

1. 保留一个备用输入法，在微信输入法中选择默认皮肤。
2. 从 LSPosed 仓库或 [GitHub Releases](https://github.com/Xposed-Modules-Repo/io.github.dipsysu.wetypeglass/releases) 下载并安装雾光的 **APK**。
3. 在 LSPosed 中启用「微信键盘·雾光」，作用域**只勾选微信输入法**（`com.tencent.wetype`）。微信和系统框架都不用勾选。
4. 保存正在输入的内容，切到备用输入法，在系统应用管理中强行停止微信输入法，再切回微信输入法。打开一个空白输入框查看效果。

> 正式版包名为 `io.github.dipsysu.wetypeglass`。若已安装开发版（`io.github.wetypeglass`），请先在 LSPosed 中停用开发版。两个版本可以同时安装，**一次只启用一个**，外观设置各自保存。

## 调整外观

<img src="../docs/images/settings.png" width="240" align="right" alt="雾光设置页">

雾光没有桌面图标。在 **LSPosed → 模块 → 微信键盘·雾光 → Run（运行）** 打开设置页。顶部示例键盘会随调整即时更新。设置自动保存在本机，收起再调出微信输入法即可查看实际效果。

- **深浅色**　默认跟随应用。Android 14 及以上会尝试根据输入框的正文颜色判断深浅。应用未提供可靠颜色时，以及在 Android 13 上，通常跟随系统。ColorOS 桌面全局搜索默认使用深色玻璃。配色判断不准时可手动固定浅色或深色。
- **键盘渐变**　原色之外有七款渐变。渐变强度调到 0% 或选「原色」即恢复原有玻璃效果。
- **玻璃效果**　透光度决定能看到多少背景，模糊半径决定背景细节有多清晰。想遮住背景，可将透光度调到 0%。固定深色时会适当降低透光量，方便在亮背景上看清白字。
- **按键和候选词**　键帽圆角和边缘高光可以分别调整。首选词默认使用微信绿，也可选湖蓝、靛蓝、鸢尾紫、玫瑰粉或琥珀橙。

「恢复默认」会还原雾光的默认外观。想恢复微信输入法原来的皮肤，请在 LSPosed 中停用雾光，再按安装步骤第 4 步重载输入法。无需清除输入法数据。

<br clear="right">

## 兼容性

| 状态 | 适用范围 |
| --- | --- |
| 🟢 **已实测** | OPPO Find X9 Pro（PLG110），ColorOS 17 / Android 17。微信输入法 4.0.2（60201），默认皮肤，竖屏 26 键和数字面板。 |
| 🟡 **理论兼容** | 雾光不检查手机品牌。其他机型需运行 Android 13 及以上并启用 LSPosed，建议先用微信输入法 4.0.2 的默认皮肤测试。 |
| ⚪ **待验证** | 其他微信输入法版本、自定义皮肤、横屏、悬浮键盘和手写布局。 |

系统不支持或未开启跨窗口模糊时，键盘会使用不透明底板。调整键盘高度或更换皮肤可能影响圆角和高光。

## 反馈

欢迎在 [Issues](https://github.com/DipsySu/WeTypeGlass/issues) 分享兼容性测试结果，附上机型、系统版本、微信输入法版本、皮肤、键盘布局和实际效果。如有异常，请补充复现步骤。建议用空白搜索框复现，截图仅保留键盘区域，遮去私人候选词和剪贴板建议。

<div align="center">
<sub>雾光是独立开发的第三方外观模块 · <a href="https://github.com/DipsySu/WeTypeGlass">源码</a> · <a href="https://github.com/DipsySu/WeTypeGlass/blob/main/listing/PRIVACY.md">隐私说明</a></sub>
</div>
