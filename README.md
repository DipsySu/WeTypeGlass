<div align="center">

<img src="listing/icon.png" width="96" alt="微信键盘·雾光的图标">

# 微信键盘·雾光 WeTypeGlass

**给微信输入法的默认皮肤换上磨砂玻璃键帽**

![版本 2.2.1](https://img.shields.io/badge/%E7%89%88%E6%9C%AC-2.2.1-4F8EF7) ![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white) ![LSPosed 模块](https://img.shields.io/badge/LSPosed-%E6%A8%A1%E5%9D%97-4F8EF7) ![作用域仅微信输入法](https://img.shields.io/badge/%E4%BD%9C%E7%94%A8%E5%9F%9F-%E4%BB%85%E5%BE%AE%E4%BF%A1%E8%BE%93%E5%85%A5%E6%B3%95-07C160)

</div>

雾光为微信输入法的默认皮肤加上磨砂底板、圆角键帽和柔和的边缘高光，内置七款键盘渐变配色，也可以自己配一款。键位、触摸范围、拼音联想和候选排序都沿用微信输入法的设置。

<div align="center">
<table>
  <tr>
    <td align="center"><img src="docs/images/light-green.png" width="380" alt="跟随浅色应用的键盘截图，首选词为微信绿"></td>
    <td align="center"><img src="docs/images/dark-orange.png" width="380" alt="固定深色、雾光渐变的键盘截图，首选词为琥珀橙"></td>
  </tr>
  <tr>
    <td align="center"><sub>跟随浅色应用 · 微信绿</sub></td>
    <td align="center"><sub>固定深色 · 雾光渐变 · 琥珀橙</sub></td>
  </tr>
</table>
<sub>两张截图来自同一个系统设置搜索框。左图使用默认设置，键盘渐变为「原色」。右图选了雾光渐变，并调大了键帽圆角和边缘高光。</sub>
</div>

## 配色方案

七款渐变会铺在候选栏和键盘底板下。浅色、深色各自保存一套外观，选择「跟随应用」时会随应用切换，选择固定模式时只使用指定的一套。选中的首选词和键帽一起透出底下的颜色。

<div align="center">
<img src="docs/images/palette.jpg" width="880" alt="配色海报：雾光、香槟、抹茶、东京夜、加州霞、冰川、紫藤七款渐变的深色与浅色键盘截图">
<br>
<sub>键盘均为真机截图，渐变强度为默认的 75%。背景为生成的装饰图。</sub>
</div>

## 安装与更新

1. 准备好可用的 LSPosed 和微信输入法，保留一个系统输入法备用。先在微信输入法中选择默认皮肤。
2. 从 LSPosed 仓库或 [GitHub Releases](https://github.com/DipsySu/WeTypeGlass/releases) 下载雾光的 **APK**，用安卓系统安装。它没有桌面入口。源码 ZIP 用于开发，无需在 KernelSU 或 Magisk 中刷入。
3. 在 LSPosed 中启用「微信键盘·雾光」，作用域只勾选 **微信输入法**（`com.tencent.wetype`）。微信、系统框架和其他输入法均无需勾选。
4. 保存未完成的输入，暂时切到备用输入法。停止微信输入法，再切回微信输入法，用一个空白输入框查看效果。更新或禁用后也按这一步重载。

**覆盖更新**　请使用同一包名、同一签名的升级包。正式版为 `io.github.dipsysu.wetypeglass`，开发版保留 `io.github.wetypeglass`。可以同时安装，设置独立，**请只在 LSPosed 启用其中一个版本**。

**恢复微信输入法原样**　先切到备用输入法，禁用或卸载雾光，再重载微信输入法。无需清除输入法数据。

## 调整外观

雾光没有桌面图标。在 **LSPosed → 模块 → 微信键盘·雾光 → Run（运行）** 打开设置页。顶部示例键盘会随调整即时更新。设置自动保存在本机，收起再调出微信输入法即可查看实际效果。

- **深浅色**　默认跟随应用，也可固定浅色或深色。「跟随应用」下，点「浅色用」或「深色用」旁的色样切换预览，分别设置渐变、透光度、模糊、圆角、高光和首选词颜色。切换预览不会锁定键盘的配色。
- **键盘渐变**　默认「原色」，不加渐变。另有雾光、香槟、抹茶、东京夜、加州霞、冰川、紫藤七款，也可以选「自定义」，拖动两条色带各定一个颜色，自己配一款。渐变强度默认 75%，调到 0% 或选回「原色」即恢复原有玻璃效果。
- **玻璃效果**　透光度（默认 44%）决定能看到多少背景，模糊半径（默认 23 dp）决定背景细节有多清晰。想遮住背景，可将透光度调到 0%。固定深色时会适当降低透光量，方便在亮背景上看清白字。
- **按键和候选词**　键帽圆角（默认 8 dp）和边缘高光（默认 50%）可以分别调整。首选词默认使用微信绿，也可选湖蓝、靛蓝、鸢尾紫、玫瑰粉或琥珀橙。
- **主题收藏**　点右上角「主题收藏」保存两套外观、配色模式和按压反馈设置。点收藏名即可应用，保存同名主题时会先确认是否更新。
- **液态玻璃按压反馈**　点顶部示例键盘的字母可预览下压和回弹。深浅色共用一个开关。实际键盘依靠普通按键气泡触发动效，关闭按键气泡后不会触发。

「恢复默认」会还原两套默认外观、跟随应用和按压反馈，已收藏主题会保留。页面底部的「运行状态」显示最近一次调出键盘时的实际情况：键位比例是否匹配、背景是否用了系统模糊、按键气泡是否适配当前的微信输入法版本。悬浮、全屏这类没有套用玻璃的键盘，收起后也会如实显示。安装或更新后，如果它提示还没有收到上报，或者页面底部提示微信输入法尚未读取过设置，请先重载输入法，回到设置页，再调出一次键盘。预览使用固定样例，实际效果会随应用背景和系统模糊能力变化。

<div align="center">
<img src="docs/images/settings.png" width="300" alt="雾光设置页中浅色使用紫藤，深色使用原色，顶部可打开主题收藏">
</div>

## 兼容性

| 状态 | 适用范围 |
| --- | --- |
| 🟢 **已实测** | OPPO Find X9 Pro（PLG110），ColorOS 17 / Android 17。微信输入法 4.0.2（60201），默认皮肤，竖屏 26 键和数字面板。悬浮键盘保持微信输入法原样，不套用玻璃。 |
| 🟡 **理论兼容** | 雾光不检查手机品牌。其他机型需运行 Android 13 及以上并启用 LSPosed，建议先用微信输入法 4.0.2 的默认皮肤测试。 |
| ⚪ **待验证** | 其他微信输入法版本、自定义皮肤、横屏和手写布局。 |

键帽轮廓随键盘宽度缩放，其他分辨率目前只做过模拟测试。键位不匹配时会沿用原键轮廓着色。系统不支持或未开启跨窗口模糊时，底板会改用不透明渐变。长期耗电尚未测试。

## 配色与隐私

选择「跟随应用」时，Android 14 及以上会尝试按当前输入框的正文颜色估计背景。浅字使用深色玻璃，深字使用浅色键盘。对密码框、禁止个性化学习的输入框、颜色不明确或未提供样式的应用，以及 Android 13，使用系统主题。ColorOS 桌面全局搜索保留深色玻璃。应用内切换主题后，必要时收起再打开键盘。选择「浅色」或「深色」可固定配色。

设置页在本机保存配色模式、浅色与深色各九项外观参数，以及按压反馈开关，并通过[只授予读取权限的接口](https://github.com/DipsySu/WeTypeGlass/blob/main/app/src/main/java/io/github/wetypeglass/StyleProvider.java)提供当前生效的配置给微信输入法。主题收藏单独保存在模块私有目录，输入法不会读取收藏名称或列表。预览使用本地绘制的示例键盘和候选词。每次调出键盘，输入法会在同一个接口的查询里带上四个数字报给设置页：键盘区域的宽和高、有没有套用玻璃和系统模糊、输入法里运行的模块版本。雾光把这四个数字和收到的时间存在本机，设置页底部的「运行状态」据此显示键位比例是否匹配。接口不接收其他内容。

渲染代码在输入法进程内运行。自动配色通过输入连接请求文字样式，只取颜色用于判断，使用应用包名识别桌面搜索。按压反馈仅跟随已显示的普通按键气泡的位置和显隐，不读取触摸、按键或编辑内容。模块不采集输入内容、按键或剪贴板，不截屏，不写入应用访问历史。清单没有声明网络或存储权限。安装前可检查[入口](https://github.com/DipsySu/WeTypeGlass/blob/main/app/src/main/java/io/github/wetypeglass/GlassHook.java)和[配色判断](https://github.com/DipsySu/WeTypeGlass/blob/main/app/src/main/java/io/github/wetypeglass/EditorTone.java)。

## 开发与反馈

- [构建与测试](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/BUILDING.md)
- [正式签名与 1Password 配置](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/SIGNING.md)
- [LSPosed 收录与发布](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/PUBLISHING.md) · [隐私说明](https://github.com/DipsySu/WeTypeGlass/blob/main/listing/PRIVACY.md)
- [版本记录](https://github.com/DipsySu/WeTypeGlass/blob/main/CHANGELOG.md)
- 欢迎在 [Issues](https://github.com/DipsySu/WeTypeGlass/issues) 分享兼容性测试结果，附上机型、系统版本、微信输入法版本、皮肤、键盘布局和实际效果。如有异常，请补充复现步骤。截图只保留键盘区域，避开聊天、剪贴板建议和私人候选词。

这是独立的第三方外观模块，未附带微信输入法或小布输入法的安装包。
