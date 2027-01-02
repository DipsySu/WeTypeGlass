# 构建、测试与发布

## 本地开发

使用 Windows、PowerShell 7、JDK 17 或更新版本、Android SDK Platform 36 和 Build Tools 36.0.0。构建脚本直接调用 Android SDK 工具，无需 Gradle。

在项目根目录运行以下命令。

```powershell
pwsh -NoProfile -File .\build.ps1
```

可用 `-Sdk`、`-BuildTools`、`-Jdk` 指定其他安装位置或工具版本。SDK 依次从参数、`ANDROID_HOME`、`ANDROID_SDK_ROOT`、PATH 中的 adb 和当前用户默认 SDK 目录查找。JDK 可通过 `JAVA_HOME` 或 PATH 中的 javac 提供。

首次构建会从 Maven Central 下载并校验 `io.github.libxposed:{api,service,interface}:102.0.0` AAR，缓存在 `.build/deps/`（其中 `api` 严格 `compileOnly` 不打包入 DEX，`service` 与 `interface` 随模块打包以提供 `XposedProvider` 和 `RemotePreferences`）。构建脚本同时校验 `META-INF/xposed/*` 元数据、入口类、零权限策略、APK 签名和对齐。默认产物为 `dist/WeTypeGlass.apk`，使用本机 `%LOCALAPPDATA%\WeTypeGlass\signing\development.p12` 开发签名。保留本机已有签名可继续覆盖开发版。

## 运行测试

在安装了 Python 3.10 的机器上，可用以下方式创建独立环境并运行 Java 与着色测试。

```powershell
py -3.10 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r .\tests\requirements.txt
.\build.ps1 -RunTests -Python .\.venv\Scripts\python.exe
```

- `EditorToneTest.java` 使用本机 JVM 测试文字透明度、色差、亮度阈值及回退判断。
- `GlassStyleTest.java` 验证默认值、越界处理、自定义渐变的取色和固定深色模式的透光范围。
- `ThemeSettingsTest.java` 验证旧版单套外观迁移为深浅两套、配置编码、按压反馈开关和收藏使用的完整主题快照。
- `CuratedThemesTest.java` 检查六套精选的顺序、深浅配对和还原。`ThemeFileTest.java` 覆盖 UTF-8 编码、版本、大小、整数范围和无损往返。`GalleryTest.java` 对照内置主题与 `gallery/themes` 下的文件，并验证社区目录下的主题可以解码。
- `StudioHistoryTest.java` 验证原始快照、撤销和重做、分支、去重与 30 步上限。`DayCycleTest.java` 验证晨昏时段边界、自动选择和静态构图。
- `StudioStateTest.java` 验证两套外观的独立编辑、固定模式、临时预览背景、自定义渐变和玻璃参数的局部重置。
- `TiltFilterTest.java` 使用模拟加速度检查初始握姿、屏幕旋转、平滑过渡、位移边界和静止过滤。
- `GlassStatusTest.java` 验证键盘比例的判断、未套用玻璃和启用失败的上报、键盘收起时还要不要补报，以及对格式不对或越界的状态上报的处理。
- [工作室真机回归记录](OPTICS_VALIDATION.md)包含微信输入法实测、帧耗时对照与整机功耗的测量限制。
- 可选的 Android 13+ 材质测试需要 Bash、JDK 17、Android SDK 平台 36、Build Tools 35.0.0 和 adb。设置 `ANDROID_HOME` 和测试机的 `ANDROID_SERIAL` 后运行 `bash tests/android/run-material-bench.sh`。脚本在设备临时目录执行一个独立进程，退出时清理，不安装应用。它检查尺寸、内边距、圆角、模糊、主题变化和按压复位，分别计时当前源码中新建材质、复用静态效果和切换颜色的 CPU 开销。测量不包含窗口绘制。
- 可选的旧版画面回归检查需要另一份可信的 `12-2.3.0` 源码。运行 `python -B tests/compare_optics.py <旧版目录> --outside-glass`，逐像素检查原色、七款预设和自定义渐变的深浅键盘及气泡，共 36 张。比对范围包括底板空白、实心字形和气泡内外，排除本次调整的键面、投影与气泡边缘。去掉参数可做整图严格比较，玻璃外观改动后预期会报告差异。脚本会导入该目录的测试代码。
- `material_test.py` 最多并行运行四组独立检查，逐组输出结果，任一断言失败都会中止构建。它使用合成色块检查深浅原皮肤、目标配色、字边、圆角、按键反光、实心绿字、禁用发送键、工具栏滚动、按键气泡、渐变强度、七款经典配色和十款名画渐变的深浅色及无模糊回退。另检查浅色键盘的渐变浓度、功能键与底板的透明度和亮度差、工具栏按钮和深色键盘的配色，以及自定义渐变的两个色相在键盘和气泡上的落点。它还检查按压前后只有目标键变化、松开后恢复、气泡底边保持原位，以及功能页的图标滑过取样点时远处背景不变。自定义渐变的取色与 `GlassStyleTest.java` 中的色表核对，`GlassStatus` 的键盘比例范围、渐变的编号和名称与着色器和色表核对。此外检查渐变边缘折射、局部反光、按下时的阴影收拢、未着色键帽与气泡的左右侧光、五种形态和材质、晨昏四个时段及不同底色上的字面对比度。无需手机或个人截图。
- 真机打开「重力流动」，倾斜后放稳，检查预览、键盘和按键气泡的颜色移动是否连贯。关闭开关、定格或收起键盘后，检查对应的传感器监听是否已注销。保持试打键盘打开，息屏进入常显，检查 `dumpsys sensorservice` 不再列出 `wetypeglass.GravityFlow`，唤醒后只应恢复一个监听。未定格时，原色或强度为零也应停止监听。定格后重新开启重力时，有高光的原色允许小幅侧光移动。
- 在试打窗口确认当前输入法确实为微信输入法。分别检查原色侧光、浅色紫藤和深色东京夜，按住对比前后保持底图一致。检查横拖取消、定格后重新启动、复原、一次滑杆拖动只撤销一步、只借一项与跨深浅复制的隔离，以及重命名冲突和收藏顺序。选择随时间时，只在下次调出键盘后切换时段。
- 真机检查应使用空白测试框。在浅色、深色和跟随应用三种模式下分别改动两套外观，重载输入法后确认没有串色。保存、应用、同名覆盖、删除和恢复默认后检查收藏与当前外观。普通按键气泡出现时短按几个字母，确认只有对应键出现短暂下压并回弹。长按选择、版本或浮层类型未匹配、关闭反馈、收起键盘及系统禁用动画时，应保留原有气泡或停止动效。无需提交查询。

### 功能区切页

`check_tool_pages` 用浅色和深色的原皮肤分别渲染两套外观。移动图标、透明边缘同时经过多个行间空隙时，静止卡片、图标和间隙应逐像素不变。顶部留白被遮住或两侧底色不一致时，还要检查原有的取色回退。

在空白试打框打开左上角功能区，横滑到一半反向滑动，进入子页再返回，观察底板和固定图标。倾斜手机后保持姿势，面板高度变化时光向应连续。收起键盘、进入悬浮或全屏时，原底板应消失。分别在有系统模糊和实色回退时检查。

## 代码结构

源码位于 [app/src/main](../app/src/main)。正式版应用 ID 为 `io.github.dipsysu.wetypeglass`，开发版沿用 `io.github.wetypeglass`。两个版本共用 Java 命名空间 `io.github.wetypeglass` 和 libxposed API 102 入口（`META-INF/xposed/java_init.list`）。构建脚本在临时目录生成各自的清单和 `ModuleIdentity.java`，并自动重写 `XposedProvider` / `StyleProvider` / `ThemeShareProvider` 的 authority，确保模块配置与状态通道严格隔离。作用域通过 `META-INF/xposed/scope.list` 与 `staticScope=true` 锁定为 `com.tencent.wetype`，并自动适配其任意 `InputMethodService` 子类与悬浮 `PopupWindow`。

| 文件 | 职责 |
| --- | --- |
| `AndroidManifest.xml`、`resources/META-INF/xposed/*`、`res/values/strings.xml` | 版本、API 102 元数据（`module.prop` / `java_init.list` / `scope.list`）、`XposedProvider` 与模块说明 |
| `GlassApp.java` | 模块应用入口，启动即注册 `XposedServiceHelper` 监听并向微信输入法授予状态回传 URI 权限 |
| `GlassHook.java` | `XposedModule` 入口、窗口生命周期、悬浮窗监听与 `autoHotReload` 原子替换 Hook |
| `HostBridge.java`、`SelfDrawSchema.java`、`KeySpec.java`、`KeyLayoutMap.java` | 动态反射探测自绘键盘与顶栏按钮、双表 `BitmapShader` 键帽查找图与多会话按压桥接 |
| `ImeSurface.java`、`PlateMaterial.java` | 富媒体（表情/贴纸/剪贴板）面板分层隔离与氛围毛玻璃底板 |
| `GlassSession.java` | 视图绑定、布局检查、深浅外观切换、按压反馈、状态上报与释放 |
| `GlassPrograms.java` | 在输入法服务内复用键盘和两种气泡的着色器，收起时清除按压位置和倾斜参数，服务销毁时释放 |
| `EditorTone.java` | 在符合条件的输入框上请求一次文字样式，按正文颜色估计配色 |
| `GlassMaterial.java` | RuntimeShader 和 AGSL，负责玻璃、键帽、图标和候选词 |
| `GradientPalette.java` | 渐变名称和实际键盘使用的色值，编号 0 保留原色。键盘底板与按键气泡共用其中的渐变色场 |
| `KeyBubbles.java`、`KeyBubbleMaterial.java` | 单独处理输入法窗口中的普通和长按气泡，复用键盘配色与高光，并只由普通气泡的位置驱动按压反馈 |
| `Backdrop.java` | 有限区域的背景模糊与失败回退 |
| `SettingsActivity.java`、`StudioState.java` | LSPosed 设置入口、渐变、玻璃和按键三页的状态、运行状态和恢复默认 |
| `KeyboardPreview.java` | 固定样例键盘、本地对比背景、按压、横拖、定格和对比预览 |
| `Optics.java`、`DayCycle.java`、`StudioDaylight.java` | 光向和构图、时段映射和晨昏色带 |
| `StudioHistory.java`、`StudioTryout.java` | 本次打开设置的编辑历史和临时试打窗口 |
| `StudioUi.java`、`StudioIcon.java`、`MistArtwork.java` | 原生控件、弹层、图标、渐变色卡与页首底色 |
| `CuratedThemes.java`、`ThemeSwatch.java`、`ThemeLandscape.java` | 精选外观、随预览切换的六幅风景与自定义收藏色卡 |
| `ThemeFile.java`、`StudioExchange.java`、`ThemeShareProvider.java` | 本地文件编解码、系统文档选择器、分享面板与只读缓存 |
| `ThemeSnapshots.java`、`ThemePoster.java` | 离屏渲染固定样例和生成分享图 |
| `StudioLibrary.java`、`ThemeLibrary.java` | 收藏的保存、同名更新、应用、借用、重命名、排序、删除和本地存储 |
| `ThemeSettings.java`、`GlassStyle.java`、`StyleProvider.java`、`StyleReader.java` | 深浅两套外观和各自的重力流动开关、模式与按压开关、定向只读授权、输入法异步读取 |
| `GravityFlow.java`、`TiltFilter.java` | 仅在启用渐变的可见表面监听加速度计，以初始握姿为基准平滑位移，变化足够大时才更新渐变，每秒最多 24 次 |
| `PressPulse.java` | 一次短促的下压与回弹动画，在静止时不保持动画任务 |
| `GlassStatus.java` | 键盘向设置页上报的四个数字，以及键位比例是否匹配、玻璃是套用了、没有套用还是启用失败的判断 |

预设 1 延续旧版「雾光」预览。预设 2 至 7 参考观默的[柔雾渐变](https://x.com/guanmo_ai/status/2133805710861291976)、[电影胶片渐变](https://x.com/guanmo_ai/status/2132777694077010273)和[呼吸感柔雾渐变](https://x.com/guanmo_ai/status/2135919388473913687)。编号 8 是「自定义」，四个色标由 `GlassStyle.customStops()` 按两个色相算出，在 `GradientPalette.COLORS` 中用 `null` 占位，画法与预设 6、7 相同。

预设 9 至 18 按观默的[名画渐变](https://x.com/guanmo_ai/status/2136753886832558090)原图顺序取色。四个色标依次是上方纸色、左侧主色、右侧主色和底部墨色。「原样」使用键盘和气泡共享的色场，其余形态沿用所选形态的分布。设置页色卡和软件绘制的预览用两层线性渐变近似原样。

渐变色场只在底板上计算。深色键帽、深色首选词底块、按键气泡和浅色键盘的功能键都从底板取色，浅色功能键连透明度也跟随底板。高透光度下，着色器用预乘 RGB 估计纯黑背景上的亮度，给功能键和底板分别设置亮度下限。调整配色后，用「东京夜」30% 在透光度 44、50、60、70、80 下检查分词、123、删除和换行。将实心笔画与同键空白处分别合成到纯黑背景上，对比度应至少为 4.5∶1。另在灰色背景上检查键面仍比底板深一档。

编号会写入设置、收藏和主题文件。增加新款时保留已有编号，从 19 起追加，并同步 `GlassStyle.MAX_GRADIENT`、`GradientPalette` 的名称和色标、设置页 `SettingsActivity.gradients()` 的色卡排布及测试中的编号检查。

按键气泡与长按选符浮层通过包名前缀与非容器几何比例自动识别，不依赖写死宿主版本号或混淆类名。背景模糊使用系统跨窗口模糊接口，不支持的机型自动回退为实色底板。

## 主题文件

`.wtg` v2 采用具名 JSON 格式（`format="WeTypeGlass"`, `version=2`），UTF-8 编码、写入 LF、兼容导入旧版 `WeTypeGlass/1` 文件。解析时严格校验字段范围与版本边界，拒绝越界值与未知未来版本。

开发包和正式包各自使用包名加 `.XposedService`、`.style`、`.share` 作为独立 authority：前者用于 libxposed 服务绑定与 `RemotePreferences`，`.style` 仅接收微信输入法回传的诊断状态，`.share` 为临时导出的主题/分享图授予短期只读权限。

## 分享与发布

**分享试用**　优先分发正式签名的 APK，并提供版本、校验值、作用域及实测机型。接收者无需源码或签名文件。

**长期公开分发**　按 [LSPosed 收录与发布](PUBLISHING.md) 准备正式包。保留现有正式版签名。两个版本能共存，请先停用旧版本再启用另一个版本，不用卸载微信输入法。

1. 更新清单中的 `versionCode` 和 `versionName`，同步 README 的下载链接和版本记录，并添加 `distribution/notes/版本码-版本名.md`，缺少它时带标签的正式构建会中断。构建时会从清单生成 `ModuleIdentity.VERSION_CODE`，供入口日志和运行状态使用。设置页从安装包读取版本名。设置页改版后更新 `docs/images/settings.png`，更换模块图标后同步导出 `listing/icon.png`。
2. 已完成 [1Password 正式签名配置](SIGNING.md) 时运行 `.\build.ps1 -Release -OnePassword`，也可加上 `-RunTests` 和 `-Python`。使用本地密钥库时，按下方示例指定仓库外的路径和别名，签名密码由 apksigner 在终端提示输入。

```powershell
.\build.ps1 -RunTests -Python .\.venv\Scripts\python.exe -Release `
    -KeyStore "$HOME\signing\wetypeglass-release.p12" -KeyAlias wetypeglass
```

3. 检查 `dist/release/` 中的版本化 APK 与同名 `.sha256`。发布模式缺少密钥参数时会停止。签名文件、密码、开发缓存和整个 dist 目录都应留在本地。
4. 需要提供源码时，确认 Git 工作区干净，再导出已提交的文件。以下命令在本地 Git 仓库中运行。

```powershell
git status --short
git archive --format=zip --prefix=WeTypeGlass/ --output=dist/WeTypeGlass-source.zip HEAD
```

## 接口参考

[Android 文字样式过滤](https://developer.android.com/reference/android/view/inputmethod/InputConnection#CURSOR_UPDATE_FILTER_TEXT_APPEARANCE) · [正文颜色](https://developer.android.com/reference/android/view/inputmethod/TextAppearanceInfo#getTextColor()) · [AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-quick-reference) · [跨窗口模糊](https://source.android.com/docs/core/display/window-blurs)
