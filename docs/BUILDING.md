# 构建、测试与发布

## 本地开发

使用 Windows、PowerShell 7、JDK 17 或更新版本、Android SDK Platform 36 和 Build Tools 36.0.0。构建脚本直接调用 Android SDK 工具，无需 Gradle。

在项目根目录运行以下命令。

```powershell
pwsh -NoProfile -File .\build.ps1
```

可用 `-Sdk`、`-BuildTools`、`-Jdk` 指定其他安装位置或工具版本。SDK 依次从参数、`ANDROID_HOME`、`ANDROID_SDK_ROOT`、PATH 中的 adb 和当前用户默认 SDK 目录查找。JDK 可通过 `JAVA_HOME` 或 PATH 中的 javac 提供。

首次构建会下载并校验 Xposed API 82，缓存在 `.build/deps/`，只用于编译。构建脚本校验入口类和 APK 签名，并检查对齐。默认产物为 `dist/WeTypeGlass.apk`，使用本机 `%LOCALAPPDATA%\WeTypeGlass\signing\development.p12` 开发签名。保留本机已有签名可继续覆盖开发版。

## 运行测试

在安装了 Python 3.10 的机器上，可用以下方式创建独立环境并运行 Java 与着色测试。

```powershell
py -3.10 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r .\tests\requirements.txt
.\build.ps1 -RunTests -Python .\.venv\Scripts\python.exe
```

`build.ps1 -RunTests` 和 CI 的测试任务都调用 `tests/run_tests.py`。若只跑离线测试，在已安装 `tests/requirements.txt` 的 Python 环境设置 `JAVA_HOME` 和 `ANDROID_HOME` 后运行 `python -B tests/run_tests.py`。也可传 `--jdk <JDK目录> --platform <android-36/android.jar>`。请保留 Python 断言，禁用断言会使材质检查报错。PowerShell 构建还会运行 `tests/ManifestPermissionsTest.ps1` 检查换肤权限。默认执行全部渲染测试，缺少 Skia 的环境可以显式传入 `-SkipSkia`，或给 Python 脚本传 `--skip-skia`。

- 自动编译并运行 `tests/*Test.java` 和 `tests/host` 中的测试入口。后者用独立的 Android 和 Xposed 替身检查退格键重新定位、切页交接和不同安装包的配置隔离，不参与 APK 构建。
- 运行 `tests/android/` 下的 `test_panel_frames.py`、`test_page_targets.py`、`test_hold_frames.py` 和材质检查 `tests/material_test.py`。材质检查自动发现无参 `check_*`，包括退格图标与动作、单手键帽、符号和表情底栏。传参检查由对应场景调用。
- 在 CI 中只编译 Android 材质基准，无需设备。单独验证编译可运行 `bash tests/android/run-material-bench.sh --compile-only`，两种入口共用 `tests/android/material-bench.args`。实测耗时仍需另接测试机。

- 可选的工作室界面回归使用独立 Android 模拟器和全新开发包（`io.github.wetypeglass`）。以 360 × 792 dp 竖屏、默认字号和可用的系统软键盘运行 `python -B tests/android/check_studio_recents.py emulator-5554`，替换为自己的模拟器序列号。脚本在两套外观中检查退出试打后的最近配色和控件位置，再添加第四个色点，检查端点保护、切换时的布局、读屏描述和试打恢复。它会改变测试应用的配色和历史，不会清除数据，也不在离线 CI 中调用。

- `EditorToneTest.java` 使用本机 JVM 测试文字透明度、色差、亮度阈值及回退判断。
- `GlassStyleTest.java` 验证默认值、越界处理、自定义渐变的取色和固定深色模式的透光范围。
- `ThemeSettingsTest.java` 验证旧版单套外观迁移为深浅两套、配置编码、按压反馈开关和收藏使用的完整主题快照。
- `CuratedThemesTest.java` 检查六套精选的顺序、深浅配对和还原。`ThemeFileTest.java` 覆盖 UTF-8 编码、版本、大小、整数范围和无损往返。`GalleryTest.java` 对照内置主题与 `gallery/themes` 下的文件，并验证社区目录下的主题可以解码。
- `StudioHistoryTest.java` 验证原始快照、撤销和重做、分支、去重与 30 步上限。`DayCycleTest.java` 验证晨昏时段边界、自动选择和静态构图。
- `StudioStateTest.java` 验证两套外观的独立编辑、固定模式、临时预览背景、自定义渐变和玻璃参数的局部重置。
- `TiltFilterTest.java` 使用模拟加速度检查初始握姿、屏幕旋转、平滑过渡、位移边界和静止过滤。
- `BackspaceMotionTest.java` 覆盖极短点击、连点、按住、上滑、滑回、切页和重绘停止条件。`material_test.py` 对照 `tests/fixtures/fusion.svg` 检查静止图标，并验证转头和咬合只改变图标内部的像素。
- 在微信输入法 4.0.2 默认皮肤的竖屏 26 键上打开退格键选项和按压反馈，用固定样本对照原生键的删除结果。检查上滑选中、滑回、左滑、按住时切页和关闭系统动画，再切到数字、九键、符号页检查原生退格键。录屏只保留测试键盘区域。
- `material_test.py` 的 `check_category_footer` 覆盖表情和符号两种底栏的箭头、圆角、阴影、图标边缘与按下状态。真机分别从笑脸键和「123 → 符号」进入，切换分类，按住绿色返回键再松开，按[底栏取样记录](OPTICS_VALIDATION.md#表情和符号页的返回键)复核浅色和深色。
- `GlassStatusTest.java` 验证键盘比例的判断、未套用玻璃和启用失败的上报、键盘收起时还要不要补报，以及对格式不对或越界的状态上报的处理。
- `RecentColorsTest.java` 检查最近四款配色去重、自定义双色重选、损坏记录与深浅色切换。
- `CompatibilityReportTest.java` 检查报告字段、未知与过期状态、版本差异、比例、气泡适配和元数据净化。
- `material_test.py` 还覆盖单手模式的四角、底排、侧栏和工具栏，检查数字返回、蓝色提交与未知布局回退。
- [工作室真机回归记录](OPTICS_VALIDATION.md)包含微信输入法实测、帧耗时对照与整机功耗的测量限制。
- 可选的 Android 13+ 材质测试需要 Bash、JDK 17、Android SDK 平台 36、Build Tools 35.0.0 和 adb。设置 `ANDROID_HOME` 和测试机的 `ANDROID_SERIAL` 后运行 `bash tests/android/run-material-bench.sh`。脚本在设备临时目录执行一个独立进程，退出时清理，不安装应用。它检查尺寸、内边距、圆角、模糊、主题变化和按压复位，分别计时当前源码中新建材质、复用静态效果和切换颜色的 CPU 开销。测量不包含窗口绘制。
- 可选的旧版画面回归检查需要另一份可信的 `12-2.3.0` 源码。运行 `python -B tests/compare_optics.py <旧版目录> --outside-glass`，逐像素检查原色、七款预设和自定义渐变的深浅键盘及气泡，共 36 张。比对范围包括底板空白、实心字形和气泡内外，排除本次调整的键面、投影与气泡边缘。去掉参数可做整图严格比较，玻璃外观改动后预期会报告差异。脚本会导入该目录的测试代码。
- `material_test.py` 最多并行运行四组独立检查，逐组输出结果，任一断言失败都会中止构建。它使用合成色块检查深浅原皮肤、目标配色、字边、圆角、按键反光、实心绿字、禁用发送键、工具栏滚动、按键气泡、渐变强度、七款经典配色和十款名画渐变的深浅色及无模糊回退。另检查浅色键盘的渐变浓度、功能键与底板的透明度和亮度差、工具栏按钮和深色键盘的配色，以及自定义渐变的两个色相在键盘和气泡上的落点。它还检查按压前后只有目标键变化、松开后恢复、气泡底边保持原位，以及功能页的图标滑过取样点时远处背景不变。自定义渐变的取色与 `GlassStyleTest.java` 中的色表核对，`GlassStatus` 的键盘比例范围、渐变的编号和名称与着色器和色表核对。此外检查渐变边缘折射、局部反光、按下时的阴影收拢、未着色键帽与气泡的左右侧光、五种形态和材质、晨昏四个时段及不同底色上的字面对比度。无需手机或个人截图。
- 真机打开「重力流动」，倾斜后放稳，检查预览、键盘和按键气泡的颜色移动是否连贯。关闭开关、定格或收起键盘后，检查对应的传感器监听是否已注销。保持试打键盘打开，息屏进入常显，检查 `dumpsys sensorservice` 不再列出 `wetypeglass.GravityFlow`，唤醒后只应恢复一个监听。未定格时，原色或强度为零也应停止监听。定格后重新开启重力时，有高光的原色允许小幅侧光移动。
- 在试打窗口确认当前输入法确实为微信输入法。分别检查原色侧光、浅色紫藤和深色东京夜，按住对比前后保持底图一致。检查横拖取消、定格后重新启动、复原、一次滑杆拖动只撤销一步、只借一项与跨深浅复制的隔离，以及重命名冲突和收藏顺序。选择随时间时，只在下次调出键盘后切换时段。
- 真机检查应使用空白测试框。在浅色、深色和跟随应用三种模式下分别改动两套外观，重载输入法后确认没有串色。保存、应用、同名覆盖、删除和恢复默认后检查收藏与当前外观。普通按键气泡出现时短按几个字母，确认只有对应键出现短暂下压并回弹。长按选择、版本或浮层类型未匹配、关闭反馈、收起键盘及系统禁用动画时，应保留原有气泡或停止动效。无需提交查询。

### 试打调色

在预览包和独立测试配置里选择「跟随应用」。宽 360 dp、默认字号、三排键盘预览下，从浅色「紫藤」换到「名画 → 泳池」。确认无需滚动即可看到强度。打开试打，输入八个固定数字，将光标放在第 4 个数字后。拖动强度从 75% 到 40%，确认键盘色彩随之改变，输入框有焦点，文字和光标位置保持不变。退出、撤销一步并重开，应回到 75%，试打为空。检查另一套配置逐项不变。放大字号和预留底部导航栏后复查按钮与滚动。

在全拼下分别保留未选的拼音、展开候选、选词上屏、上屏后再继续拼音。每种状态连点两次清空，再按 `a`，和空白时单独按 `a` 的拼音行比较。九键再试一次，英文及数字键盘清空后应留在原面板。旧版输入法或无法确认布局时只清已上屏文字。试打期间不要使用个人文字、剪贴板或外发动作。

### 全尺寸与单手底栏

`check_category_bar_widths` 在同一套底栏上交替改变上方左右两侧的色块，验证图案不能干扰表情与符号分类栏。实机以默认深色皮肤分别试浅色、深色覆盖。全尺寸和左右手状态下，查看返回键的静止和按压态、图标边缘、下边缘投影。只需查看分类栏，无须选取或发送表情。

### 功能区切页

`check_toolbar_handoff` 交换上方工具栏和下方键盘、功能区的绘制顺序，核对相同工具栏的像素。`check_toolbar_insert` 从 30% 到 110% 缩放第一格的撤销键，检查右边五个按钮不动、回弹时左缘完整。另有定制页减号、单手模式侧栏、手写找字返回键和笔迹的合成样例。`PanelMotionTest` 检查退出定制时的滚动偏差，以及手动横滑、已对齐和未知布局时的回退。

真机用空白试打框输入一串测试数字，从退格键上滑清空，慢放检查撤销出现前后相邻图标的圆底。再打开「定制工具栏」，不增删工具，直接点完成。检查第一个按钮完整可点，再手动横滑并反向滑回。分别切换浅色、深色和左右手布局，核对侧栏展开和收起时的对比度，最后恢复全尺寸。

`check_font_strip` 和 `check_layout_selection` 分别在字体滤镜、普通和半屏手写的键盘选择页上合成 33 级笔画边缘。检查深浅外观下的亮度过渡、绿色选中状态、关闭图标，以及控件轮廓不符合预期时的回退。真机检查时先打开「键盘选择」，观察当前布局的文字和图标，再从功能区第三页进入「字体滤镜」，横滑到末尾后滑回，不选字体。关闭后如首格出现最近使用的入口，进入「定制工具栏」直接点完成，核对工具顺序。

`check_tool_pages` 用浅色和深色的原皮肤分别渲染两套外观。移动图标、透明边缘同时经过多个行间空隙时，静止卡片、图标和间隙应逐像素不变。顶部留白被遮住或两侧底色不一致时，还要检查原有的取色回退。

在空白试打框打开左上角功能区，横滑到一半反向滑动，进入子页再返回，观察底板和固定图标。倾斜手机后保持姿势，面板高度变化时光向应连续。收起键盘、进入悬浮或全屏时，原底板应消失。分别在有系统模糊和实色回退时检查。

### 离线复算功能区首帧

`tests/android/panel_frames.py` 只用 Python 标准库，不连接设备。每次只操作同一个按钮，先打开再收起。两次点击之间让画面静止至少 300 ms，不录屏。操作前后各取一次 `dumpsys gfxinfo` 的 `framestats`，只保留同一进程的 `InputMethod` 窗口 CSV 表头和数据行。不要保存输入内容或其他窗口信息。

将每组的文件命名为 `baseline-1-panel-start.csv`、`baseline-1-panel-end.csv`，从 1 连续编号。第 0 轮用来预热，不计入结果。第二组可以用 `candidate` 替代 `baseline`。以下示例每组 12 轮。

```sh
python -B tests/android/test_panel_frames.py
python -B tests/android/panel_frames.py captures baseline candidate --rounds 12
```

工具核对前后快照是否重叠，剔除已有帧，取两段中各自第一帧带输入事件的记录。缺轮、额外点击、首帧标记异常或无有效呈现时间会中止统计。输出按组和方向分别给出样本数、超过本帧截止时间的次数、各时间区间的中位数（毫秒）。`done_ms` 和 `present_ms` 从 `IntendedVsync` 算起，`after_input_ms` 从 `HandleInputStart` 算至完成。区间定义与真机数据见[首帧分段复核](OPTICS_VALIDATION.md#首帧分段复核)。

### 长按连删与实际切页

只在独立测试框中试打。切换开关后先确认键位、尺寸和图标，再开始计时。关闭录屏和投屏，固定姿势、主题、布局与测试文字。三组分别保留原生图标、开启静态图标、开启图标及按压反馈。每次重新打开空试打框，写入 24 位固定测试数字，在同一位置按住退格键 1,350 毫秒。先预热一轮，再计四轮。另做松手、取消、收起键盘和系统关闭动画的检查。

只保存 `gfxinfo` 中 `InputMethod` 窗口的数字帧表与列名。按下前、松手后等约 620 毫秒、再等约 720 毫秒各采一次，按 `组名-轮次-hold-begin.csv`、`…-end.csv`、`…-idle.csv` 命名。第 0 轮不计分。下一条命令以示例组名复算。

```sh
python tests/android/hold_frames.py frames HoldDefault HoldStatic HoldBite --rounds 4 --duration-ms 1350
```

统计窗口从第一个到最后一个含输入标记的帧，包含期间没有标记的动画帧。时间取 `FrameCompleted − IntendedVsync`，p95 取升序第 ⌈0.95 × N⌉ 个值。超时按每帧的 `FrameDeadline` 判定。环形表丢失交集、按住时长偏差超过 50 毫秒、计时帧异常或观察期混入输入时整组报错。动画会增加帧数，需同时看帧数、超时绝对数和比例。观察期帧数包含整个输入法，不能单独证明某个图标是否还在动。`BackspacePulseTest` 独立检查图标的待执行回调。

功能区的首个输入帧可能仍显示上一页。要定位目标页，请在独立诊断包中记录方向、首个预绘时间、新页与顶栏一致时的绘制时间、跳过的绘制次数。两个时间均取 `System.nanoTime()`，每个开合各一行，包含预热轮。以 `python tests/android/page_targets.py frames Capture 12` 读取 `Capture.events` 和同名前缀的 12 对帧表。时间必须落在唯一的遍历区间中。切勿将这些标记加入发布包，或将呈现时刻误当作物理触摸延迟。

加上 `--phases --out target.csv` 可以拆开目标帧的各段耗时。保留完整的数值表，尤其是 `SyncStart`、`IssueDrawCommandsStart` 和 `SwapBuffers`。工具按时间顺序校验计时点，字段缺失或顺序颠倒就停止。输出的 `pre_to_page` 从切换方向首次确定算到目标页与顶栏同时可绘制，可能跨帧。`remaining_at_page` 是此刻距目标帧截止时间的有符号差值。`first_past_deadline` 指从开始处理输入到完成之间第一个严格晚于截止时间的系统标记。它只能定位超时出现的区段。各段中位数不能直接相加。

使用 `--handoff` 会同时启用 `--phases`，另需保留 `FrameStartTime`。工具按同帧、恰好多一次绘制、多次绘制分开计数。仅对恰好多一次绘制的样本拆分预绘至目标页的间隔，分界点依次为输入帧的 `SyncQueued`、下一帧的 `FrameStartTime` 与 `PerformTraversalsStart`。其他样本对应列留空。另列 `input_done_to_start`，负数表示新帧已经开始时前一帧还没完成。该列不计入前述四段。

## 代码结构

源码位于 [app/src/main](../app/src/main)。正式版应用 ID 为 `io.github.dipsysu.wetypeglass`，开发版沿用 `io.github.wetypeglass`。两个版本共用 Java 命名空间 `io.github.wetypeglass` 和 Xposed 入口。构建脚本在临时目录生成各自的清单和 `ModuleIdentity.java`，确保输入法只访问所启用版本的设置。运行范围限定为微信输入法的 `com.tencent.wetype:hld` 进程和 `WxHldService`。

| 文件 | 职责 |
| --- | --- |
| `AndroidManifest.xml`、`assets/xposed_init`、`res/values/strings.xml` | 版本、模块入口、名称与推荐作用域 |
| `GlassHook.java` | 窗口生命周期、键盘可见范围与样式回调 |
| `GlassSession.java` | 视图绑定、布局检查、深浅外观切换、按压反馈与释放 |
| `ToolPanel.java`、`PanelMotion.java` | 核对宿主布局和切页轨迹，控制功能区开合时的可见图层，并在退出定制时校正已识别的工具栏偏移 |
| `GlassPrograms.java` | 在输入法服务内复用键盘和两种气泡的着色器，收起时清除按压位置和倾斜参数，服务销毁时释放 |
| `EditorTone.java` | 在符合条件的输入框上请求一次文字样式，按正文颜色估计配色 |
| `GlassMaterial.java` | RuntimeShader 和 AGSL，负责玻璃、键帽、图标和候选词 |
| `GradientPalette.java` | 渐变名称和实际键盘使用的色值，编号 0 保留原色。键盘底板与按键气泡共用其中的渐变色场 |
| `KeyBubbles.java`、`KeyBubbleMaterial.java` | 单独处理输入法窗口中的普通和长按气泡，复用键盘配色与高光，并只由普通气泡的位置驱动按压反馈 |
| `Backdrop.java` | 有限区域的背景模糊与失败回退 |
| `SettingsActivity.java`、`StudioState.java` | LSPosed 设置入口、渐变、玻璃和按键三页的状态、运行状态和恢复默认 |
| `KeyboardPreview.java` | 固定样例键盘、本地对比背景、按压、横拖、定格和对比预览 |
| `Optics.java`、`DayCycle.java`、`StudioDaylight.java` | 光向和构图、时段映射和晨昏色带 |
| `StudioHistory.java`、`StudioTryout.java` | 编辑历史、试打浮层和实时调色，拖动期间合并写入，松手时记录一步 |
| `StudioPalette.java`、`RecentColors.java` | 形态图样、强度色带与按浅深色分开的最近配色 |
| `TryoutPanel.java` | 试打框专用的拼音重置条件。只传递可否重置，不传输入内容和布局名称 |
| `StudioUi.java`、`StudioIcon.java`、`MistArtwork.java` | 原生控件、弹层、图标、渐变色卡与页首底色 |
| `CuratedThemes.java`、`ThemeSwatch.java`、`ThemeLandscape.java` | 精选外观、随预览切换的六幅风景与自定义收藏色卡 |
| `ThemeFile.java`、`StudioExchange.java`、`ThemeShareProvider.java` | 本地文件编解码、系统文档选择器、分享面板与只读缓存 |
| `ThemeSnapshots.java`、`ThemePoster.java` | 离屏渲染固定样例和生成分享图 |
| `StudioLibrary.java`、`ThemeLibrary.java` | 收藏的保存、同名更新、应用、借用、重命名、排序、删除和本地存储 |
| `ThemeSettings.java`、`GlassStyle.java`、`StyleProvider.java`、`StyleReader.java` | 深浅两套外观和各自的重力流动开关、模式与按压开关、定向只读授权、输入法异步读取 |
| `GravityFlow.java`、`TiltFilter.java` | 仅在启用渐变的可见表面监听加速度计，以初始握姿为基准平滑位移，变化足够大时才更新渐变，每秒最多 24 次 |
| `PressPulse.java` | 一次短促的下压与回弹动画，在静止时不保持动画任务 |
| `BackspaceFeedback.java`、`BackspacePulse.java`、`BackspaceMotion.java` | 识别指定版本的退格键按压外观和上滑提示，调度图标帧，在工作室和真实键盘间共用同一套动作 |
| `GlassStatus.java` | 键盘向设置页上报的四个数字，以及键位比例是否匹配、玻璃是套用了、没有套用还是启用失败的判断 |

预设 1 延续旧版「雾光」预览。预设 2 至 7 参考观默的[柔雾渐变](https://x.com/guanmo_ai/status/2133805710861291976)、[电影胶片渐变](https://x.com/guanmo_ai/status/2132777694077010273)和[呼吸感柔雾渐变](https://x.com/guanmo_ai/status/2135919388473913687)。编号 8 是「自定义」，四个色标由 `GlassStyle.customStops()` 按两个色相算出，在 `GradientPalette.COLORS` 中用 `null` 占位，画法与预设 6、7 相同。

预设 9 至 18 按观默的[名画渐变](https://x.com/guanmo_ai/status/2136753886832558090)原图顺序取色。四个色标依次是上方纸色、左侧主色、右侧主色和底部墨色。「原样」使用键盘和气泡共享的色场，其余形态沿用所选形态的分布。设置页色卡和软件绘制的预览用两层线性渐变近似原样。

渐变色场只在底板上计算。深色键帽、深色首选词底块、按键气泡和浅色键盘的功能键都从底板取色，浅色功能键连透明度也跟随底板。高透光度下，着色器用预乘 RGB 估计纯黑背景上的亮度，给功能键和底板分别设置亮度下限。调整配色后，用「东京夜」30% 在透光度 44、50、60、70、80 下检查分词、123、删除和换行。将实心笔画与同键空白处分别合成到纯黑背景上，对比度应至少为 4.5∶1。另在灰色背景上检查键面仍比底板深一档。

编号会写入设置、收藏和主题文件。增加新款时保留已有编号，从 19 起追加，并同步 `GlassStyle.MAX_GRADIENT`、`GradientPalette` 的名称和色标、设置页 `SettingsActivity.gradients()` 的色卡排布及测试中的编号检查。

微信输入法 4.0.2（60201）的按键气泡是输入法窗口根视图下的独立子视图。普通气泡可用于定位按压反馈，长按选择气泡不参与该反馈。适配其他版本时需重新核对 `KeyBubbles` 中的视图类名和 `HOST_VERSION`。版本号或类名未匹配时保留原有气泡，避免影响其他浮层。键帽下压还要求键盘比例和原皮肤的字母键、间隙均匹配。

调整布局时，先核对 `portrait` 和 `keyBox` 的匹配条件，再补合成样本。保留未匹配布局的回退路径。背景模糊使用系统内部接口，机型差异可能影响效果。

### 图片配色与多色渐变

`-RunTests` 会编译真实的 Android 解码检查，并运行图片取色、草稿、超时后重试、历史、收藏、文件编解码及着色器测试。连接自己指定的 Android 13 以上临时模拟器后，可运行以下检查。脚本只接受模拟器，在工作区编译独立测试包，生成临时签名并在退出时卸载。不要对日用机运行。

```sh
ANDROID_SERIAL=emulator-5554 bash tests/android/run-image-sampler.sh
```

检查覆盖静态 PNG 的原调中间色和灰蓝底上的小块红色，以及灰度、透明、动画、破损数据、取消、空文件、管道、越界片段和大小限制。长边分别用 32,768 px 和 32,769 px 核对可用边界和拒绝原因。另用系统文件选择器手动检查取消和恢复。仅用合成图片，先记下两套外观，调浅色和深色后分别旋转屏幕再返回。取消后外观应保持原样，应用后一次撤销应恢复两套外观。再试四个色点，分别核对工作室、真实键盘、气泡、分享图、收藏和重新导入的两套配色。大字号时滚动到末尾检查所有操作按钮。

## 主题文件

`.wtg` 使用 UTF-8，写入 LF，兼容 CRLF，末行保留换行，最大 4096 字节。第二行是主题名，第三行保留 `ThemeSettings.encode()` 定义的 35 个十进制整数。解析时将解码后的配置重新编码比对，拒绝需要纠正的数值和未知版本。

- 预设、普通双色和「雾光双色」沿用 `WeTypeGlass/1`。两套外观都不含多色或原调时，文件到第三行结束。
- 含多色且没有原调时，使用 `WeTypeGlass/2`。第四行为 `1|浅色参数|深色参数`。单套参数按方向角、色点数、每个点的位置和色相依次用逗号连接。没有扩展的一侧用 `-`。例如 `1|90,3,0,200,40,45,100,320|-`。
- 任一套含原调时，使用 `WeTypeGlass/3`。第四行为 `2|浅色参数|深色参数`，至少一侧是原调。每侧原调为 `p:RRGGBB,RRGGBB,RRGGBB`，依次表示不透明 sRGB 起始色、中间色、结束色，十六进制字母大写。另一侧可以是原调、多色或 `-`。示例为 `2|p:B0C5DA,CAC7C5,E2C8AD|78,3,0,200,71,46,100,320`。固定白色高光不写入文件。显式保存中间色可避免从映射后的端点重新推算时产生色差。

扩展的首尾色相须与基础行一致。文件版本、扩展版本、两套内容和规范编码均通过校验后才允许预览。设置接口的 35 个基础列不变，扩展随 `ramps_v1` 传递。IPC 缺失扩展时可按基础行显示，文件导入则拒绝损坏或版本不匹配的数据。切回普通配色应清除已停用的扩展。切换回旧版应用前，请先保留支持原调版本导出的文件，旧版无法完整还原原调。

`PhotoPaletteTest` 固定调研中的蓝橙、灰蓝和米杏样本，覆盖亮暗分离、弱色占比、透明权重、双风格草稿和噪声。低饱和保护先于普通色相统计，防止压缩噪声制造多个色相峰值。对 Oklab 明度 0.32–0.89、色度不超过 0.055 的像素按 alpha 加权，覆盖整幅图至少 70% 后再检查一致性。保护未触发时沿用面积与色相筛选。颜色转换在设置端完成，键盘使用已有四个色点的着色器。

`PhotoThemeTest` 检查旧版固定样本、混合格式、坏数据、撤销和最近配色。`RampProviderTest` 与 `ramp_render_test.py` 还会在基础行完全相同的情况下只改中间色，检查缓存更新、键盘与气泡着色、透明度和零强度。

开发包和正式包各自使用包名加 `.style`、`.share` 作为两个独立接口的 authority。前者只用于微信输入法的配置通道，后者仅为临时导出文件授予读取权限。测试时可用系统文件选择器保存一份主题，比较文件内容，再分别验证取消导入、仅收藏、应用与撤销。

## 分享与发布

**分享试用**　优先分发正式签名的 APK，并提供版本、校验值、作用域及实测机型。接收者无需源码或签名文件。

**长期公开分发**　按 [LSPosed 收录与发布](PUBLISHING.md) 准备正式包。保留现有正式版签名。两个版本能共存，请先停用旧版本再启用另一个版本，不用卸载微信输入法。

1. 准备下一版时，从[发布说明草稿](../distribution/notes/next.md)保留本次贡献者鸣谢。更新清单中的 `versionCode` 和 `versionName`，同步 README 的下载链接和版本记录，并添加 `distribution/notes/版本码-版本名.md`，缺少它时带标签的正式构建会中断。构建时会从清单生成 `ModuleIdentity.VERSION_CODE`，供入口日志和运行状态使用。设置页从安装包读取版本名。设置页改版后更新 `docs/images/settings.png`，更换模块图标后同步导出 `listing/icon.png`。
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
