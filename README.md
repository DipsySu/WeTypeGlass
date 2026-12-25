<div align="center">

<img src="listing/icon.png" width="72" alt="雾光图标">

# 雾光 WeTypeGlass

微信输入法的磨砂玻璃键盘，深浅自动切换。

**[下载 2.3.0 APK](https://github.com/DipsySu/WeTypeGlass/releases/download/12-2.3.0/WeTypeGlass-2.3.0.apk)** · [LSPosed 仓库](https://github.com/Xposed-Modules-Repo/io.github.dipsysu.wetypeglass/releases/latest) · [更新记录](https://github.com/DipsySu/WeTypeGlass/blob/main/CHANGELOG.md)

<sub>Android 13+　·　LSPosed　·　微信输入法默认皮肤</sub>

<p>
  <img src="docs/images/light-green.png" width="48%" alt="浅色键盘，原色玻璃，微信绿首选词">
  <img src="docs/images/dark-orange.png" width="48%" alt="深色键盘，雾光渐变，琥珀橙首选词">
</p>

<sub>同一输入框的实机截图　·　左为原色，右为雾光渐变</sub>

</div>

## 快速上手

1. **安装 APK**　下载并安装上方的 APK。微信输入法选用默认皮肤，另保留一个备用输入法。
2. **启用模块**　在 LSPosed 启用「微信键盘·雾光」，作用域只勾选 **微信输入法**（`com.tencent.wetype`）。
3. **重载输入法**　保存正在输入的内容，切到备用输入法。在系统应用设置里强行停止微信输入法，再切回来。
4. **打开设置**　从 **LSPosed → 模块 → 微信键盘·雾光 → Run（运行）** 进入。雾光没有桌面图标。

## 自定义外观

点预览下方的 **浅色** 或 **深色**，分别设置两套外观。默认跟随应用自动切换。想一直用其中一套，点右侧的 **跟随应用**，选「固定浅色」或「固定深色」。

| 页面 | 调整项 | 试一试 |
| --- | --- | --- |
| 渐变 | 七款预设、自定义双色、强度、重力流动 | 选「紫藤」并打开重力流动，倾斜手机或横拖预览 |
| 玻璃 | 透光度、模糊半径、边缘高光 | 用纯白、纯黑或壁纸检查可读性，仅影响预览 |
| 按键 | 键帽圆角、首选词颜色、液态玻璃按压反馈 | 轻点预览里的字母，查看下压和回弹效果 |

调整会自动保存在本机，收起再调出键盘即可生效。点 **存为主题** 可以保存整套搭配，以后从右上角 **主题收藏** 一键切换。

<details>
<summary>查看设置页和七款渐变的深浅色实机对比</summary>

<p align="center">
  <img src="docs/images/settings.png" width="300" alt="雾光设置页，浅色使用紫藤，深色使用原色">
</p>

点键盘右上角的箭头可展开底排。渐变强度默认为 75%，选回「原色」或调至 0% 即可关闭渐变。

「存为主题」会一起保存深浅两套外观、配色模式和动效。保存同名主题时会先询问是否更新。

<p align="center">
  <img src="docs/images/palette.jpg" width="880" alt="雾光、香槟、抹茶、东京夜、加州霞、冰川、紫藤的深浅色对比">
  <br>
  <sub>键盘为真机截图，渐变强度 75%。海报背景为生成的装饰图。</sub>
</p>

</details>

## 常见问题

<details>
<summary>安装后没变化，或者看不到背景模糊？</summary>

确认只启用了一个雾光版本，作用域只勾选了微信输入法。微信和系统框架无需勾选。按上面的步骤重载输入法，打开一次雾光设置，再调出键盘。

回到设置页，点 **右上角 ⋯ → 运行状态**，查看最近一次键盘上报的键位比例、背景模糊和气泡适配情况。系统未开启或不支持跨窗口模糊时，雾光会使用不透明底板。悬浮、全屏等布局可能保留原样。

</details>

<details>
<summary>为什么有些应用没有自动切换深浅色？</summary>

Android 14 及以上会尝试根据输入框的正文颜色判断背景，浅色文字对应深色键盘，深色文字对应浅色键盘。Android 13 跟随系统主题。遇到密码框、禁止个性化学习的输入框或无法判断文字颜色的情况，也会跟随系统。ColorOS 桌面全局搜索保留深色玻璃。

应用内切换主题后，可以收起再打开键盘。想一直用同一套外观，点「跟随应用」切换为固定模式。

</details>

<details>
<summary>重力流动或按压反馈没有反应？</summary>

- **重力流动**　浅色和深色各有一个开关，默认关闭。先选一款渐变，将强度调到 0% 以上，再打开下方的开关。手机放稳后颜色停止更新，收起键盘后停止监听。长期耗电尚未实测。
- **按压反馈**　深浅色共用一个开关。实际键盘依靠微信输入法的普通按键气泡触发。关闭气泡、系统禁用动画或气泡版本未适配时，按压动效不会触发。

</details>

<details>
<summary>如何更新、重置外观或卸载？</summary>

- **更新**　正式版包名为 `io.github.dipsysu.wetypeglass`。使用同签名的新版 APK 覆盖安装，再重载输入法。开发版（`io.github.wetypeglass`）和预览版的设置各自独立，切换版本前请停用旧模块。
- **重置**　「玻璃 → 还原玻璃参数」只重置当前配色的三项玻璃设置。「右上角 ⋯ → 恢复默认」重置两套外观、配色模式和按压反馈，保留收藏。
- **卸载**　切到备用输入法，禁用或卸载雾光，再重载微信输入法。无需清除微信输入法数据。

</details>

## 兼容性与隐私

**已实测**　OPPO Find X9 Pro（PLG110），ColorOS 17 / Android 17，微信输入法 4.0.2（60201），默认皮肤、竖屏 26 键和数字面板。其他机型、输入法版本、自定义皮肤、横屏和手写布局仍待验证。

雾光是独立的第三方外观模块。键位、触摸范围和候选排序沿用微信输入法的设置。模块不记录输入内容、按键或剪贴板，不截屏，无网络和存储权限。配色与收藏保存在本机，重力感应读数不保存、不上传。[查看隐私说明](https://github.com/DipsySu/WeTypeGlass/blob/main/listing/PRIVACY.md)

**[反馈问题](https://github.com/DipsySu/WeTypeGlass/issues)** 时请附机型、系统和输入法版本、皮肤、键盘布局及复现步骤。截图请只保留键盘区域，避开私人候选词和剪贴板建议。

[构建与测试](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/BUILDING.md) · [正式签名](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/SIGNING.md) · [模块发布](https://github.com/DipsySu/WeTypeGlass/blob/main/docs/PUBLISHING.md)
