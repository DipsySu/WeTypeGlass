# 雾光 2.7 图片取色调研

2027-01-02 · 2.7.0-dev 接入原调前的桌面离线实验

**实现更新**　后续体验版已接入方案 C 和低饱和保护。下文「当前」指实验时的双色算法。实际兼容范围和复测数据见[原调与低饱和保护](OPTICS_VALIDATION.md#原调与低饱和保护)。

**建议保留现有的主色统计，先保护大面积的低饱和底色，再改进从主色生成渐变的方式。** 如果只能做一项，先解决小面积亮色盖过整张图的问题。如果目标是尽量还原图片，建议将「保留原调」做成可选预览，保留现在的雾光配色供对照。

## 两张最能说明问题的图

**灰蓝底上的红标。** 画面中 94% 是灰蓝 `#B8C0C8`，6% 是纯红。现有逻辑先丢掉饱和度低于 12.5% 的像素。灰蓝的饱和度只有 8%，被整片丢弃。红标覆盖率超过 5%，通过有效面积检查，结果两套主题都以红色为主。换成高饱和天空蓝，原有的小红标测试就能通过。后面再调强度无法找回灰蓝。见 [ImagePalette.java](../app/src/main/java/io/github/wetypeglass/ImagePalette.java#L20-L50) 和 [ImagePaletteTest.java](../tests/ImagePaletteTest.java)。

![灰蓝底配小红标的深浅键盘对照](images/image-palette-accent.png)

**同色相的两种蓝橙。** 灰蓝和米杏、亮蓝和鲜橙分别以 60% 和 40% 铺色，两组色相都是 210° 和 30°。两次取色都返回浅色 225° → 30°、深色 15° → 210°。使用同一强度和材质时，两次的浅色键盘逐像素相同，深色也相同。浅色中间色都是粉紫 `#FAA5F0`。这里既丢失了原图浓淡，也引入了原图没有的颜色。

| 样本 | 输入颜色 | A　当前浅色中间色 | B　只建议强度 | C　保留原调的浅色中间色 |
| --- | --- | --- | --- | --- |
| 灰蓝 × 米杏 | `#8CA0B4`、`#D2B89E` | `#FAA5F0` | 42% | `#CAC7C5` |
| 亮蓝 × 鲜橙 | `#1478DC`、`#F5820F` | `#FAA5F0` | 90% | `#C9B7C4` |

![两组蓝橙在三种方案中的浅色键盘效果](images/image-palette-light.png)

表里的色值是输入着色器的色点。玻璃层、透光度和背景会继续改变屏幕上的颜色。B 的百分比是实验参数，不代表适合每张图片的最佳值。C 保留更多冷暖关系，部分浅色主题也会显得更淡。

[ImageDraft](../app/src/main/java/io/github/wetypeglass/ImageDraft.java#L8-L20) 会沿用用户原有的非零强度，原来关闭渐变时才取默认的 75%。[GlassStyle.customStops()](../app/src/main/java/io/github/wetypeglass/GlassStyle.java#L138-L142) 用固定的三组饱和度、明度和较短色相弧的中点生成色点。[RampField](../app/src/main/java/io/github/wetypeglass/RampField.java#L7-L11) 对多色节点同样固定了饱和度与明度。增加节点数量也无法直接保留原始色调。

## 可借鉴的开源实现

| 实现 | 值得采用的设计 | 对雾光的限制 |
| --- | --- | --- |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) · Apache-2.0 | [Celebi](https://github.com/material-foundation/material-color-utilities/blob/8423f34a2301508615a2e010e9f05c20bcc8d769/java/quantize/QuantizerCelebi.java) 用 Wu 初始化，再在 Lab 空间做加权聚类。[Score](https://github.com/material-foundation/material-color-utilities/blob/8423f34a2301508615a2e010e9f05c20bcc8d769/java/score/Score.java) 综合邻近色相的像素占比、色度和颜色之间的距离。提取候选与挑选主题色可以独立调整。 | 默认评分面向主题种子色，低色度可能被过滤。没有合格候选时默认返回 `#4285F4`。雾光应沿用「不改当前主题」。 |
| [Color Thief 3.5.0](https://github.com/lokesh/color-thief) · MIT | 支持 OKLCH、按颜色类别组织色卡、区域取色。少色图保留原有颜色及数量，复杂图再做[改良中位切分](https://github.com/lokesh/color-thief/blob/master/src/quantizers/mmcq.ts)。适合借鉴候选色展示。 | 直接按面积选前两色，常会拿到纸白、暗底或两个相近色。实验使用官方 JavaScript 包，Android 端无需引入 JS 运行时。 |
| [AndroidX Palette](https://developer.android.com/develop/ui/views/graphics/palette-colors) · Apache-2.0 | [ColorCutQuantizer](https://github.com/androidx/androidx/blob/androidx-main/palette/palette/src/main/java/androidx/palette/graphics/ColorCutQuantizer.java) 按颜色空间体积切分。[Target](https://github.com/androidx/androidx/blob/androidx-main/palette/palette/src/main/java/androidx/palette/graphics/Target.java) 区分鲜艳、柔和及不同明度角色。 | [默认过滤器](https://github.com/androidx/androidx/blob/androidx-main/palette/palette/src/main/java/androidx/palette/graphics/Palette.java#L832-L862) 排除接近黑白及一部分低饱和暖色。只做源码评估，未跑 AndroidX 数值对照。 |

色彩计算参考 [Oklab 原作者的变换公式](https://bottosson.github.io/posts/oklab/) 和 [W3C 的 Oklab / OkLCh 说明](https://www.w3.org/TR/css-color-4/#ok-lab)。Oklab 是颜色空间，负责表达感知明度和两个颜色分量。聚类、判断哪些颜色值得保留、组织深浅渐变仍需分别设计。Oklab 的色相角不能直接填进现有 HSV 滑杆。

## 桌面对照

同一份长边至多 160 像素的缩略图，包含 10 张项目名画参考图、4 张公开照片和 12 组合成输入。照片使用 scikit-image 的 [咖啡](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.coffee)、[猫](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.chelsea)、[宇航员](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut)、[火箭](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.rocket)。未读取手机图片。桌面使用 Java ImageIO 等比双线性缩放，Android ImageDecoder 的解码结果仍需在设备核对。

### 哪种方案能找回画面里标出的两种颜料

只在有明确参考色的 10 张名画色卡上计分。以项目 [GradientPalette.COLORS](../app/src/main/java/io/github/wetypeglass/GradientPalette.java#L25-L46) 中每张色卡的两种颜料为参照，HSV 色相按环形距离计算。交换顺序后取两个配对里平均误差更小的那个。单主色重复一次。雾光用两套结束色，排除人为挪动的起点。角度越低表示主色相越接近标注。

| 选色方法 | 平均偏差 | 中位偏差 |
| --- | ---: | ---: |
| 当前雾光，按原始像素统计 | **3.18°** | **3.24°** |
| Google Java Celebi 16 色 → Score 选 2 色 | 6.94° | 6.05° |
| Google Java Celebi 16 色 → 雾光按数量筛选 | 13.90° | 5.94° |
| Color Thief 16 色 → 雾光按数量筛选 | 6.38° | 5.16° |
| Color Thief 16 色 → 直接选面积最大两色 | 24.16° | 9.39° |

这个指标只衡量这组图的主色相。参考图来自项目现有的设计语言，样本偏向雾光。灰白区域的色相还会放大轻微色差。数据不能说明哪套库普遍更好，也不能代替照片观感、字面清晰度和用户偏好。Color Thief 如果事先知道标注，再从它的候选色里找最近的两种，平均偏差只有 0.82°。这只说明候选覆盖得不错，不能当作自动选色成绩。若将来让用户点选替代色，这一思路值得试验。

### 复核意外结果

- 固定 [Google Java 源码版本 8423f34](https://github.com/material-foundation/material-color-utilities/tree/8423f34a2301508615a2e010e9f05c20bcc8d769/java)。灰蓝 × 米杏保持 60/40 不变，100 像素时返回两色，1,000、16,000、25,600 像素时只剩一个低色度簇，Score 回退为默认蓝。[Wu 的分割评分](https://github.com/material-foundation/material-color-utilities/blob/8423f34a2301508615a2e010e9f05c20bcc8d769/java/quantize/QuantizerWu.java#L281-L310) 先以 Java int 计算平方再赋给 double。在独立副本只将两处分子乘法提前转成 double，上述四种尺寸都恢复原有两色。改动后再跑 10 张参考图，平均偏差 3.98°。该诊断只针对这次锁定的 Java 实现，未修改应用或上游代码。
- 同一缩略图逆转像素遍历顺序。现有雾光 26/26 结果一致。Color Thief 的完整色卡按像素数量和色值排序后也都一致。Google 原始 Java 版在 14 张非合成样本上都有至少一个 RGB 分量变化，其中 8 张在两色最优配对后最大 Oklab 距离超过 0.02。先排序输入再量化则 14/14 一致。[Wsmeans](https://github.com/material-foundation/material-color-utilities/blob/8423f34a2301508615a2e010e9f05c20bcc8d769/java/quantize/QuantizerWsmeans.java) 使用固定随机种子，但不同颜色的首次出现顺序会影响初始分配。此测试只检查顺序敏感性。
- 两个外部库共用 alpha ≥ 96 预筛选，将剩余像素视为不透明。雾光依然按实际 alpha 加权。10 张计分参考图全部不透明。Color Thief 按每个像素取样，启用 OKLCH，保留库自带的近白过滤。Google 用原始输入顺序和默认过滤策略，明确指定希望获得两色。
- Apple M5、Temurin 21，14 张非合成样本，交替测量。预热 12 轮后各 336 次。雾光原版中位数约 0.060 ms，P95 约 0.085 ms。Google Java 含可见像素整理、量化和评分，中位数约 1.75 ms，P95 约 5.12 ms。没有计入解码、预览和文件访问。只代表此次桌面运行，不推算真机用时。

## 建议如何落地

1. **优先保护大面积弱色。** 保留原有透明度、面积、色相平滑和次色门槛。原算法拒绝或只找到一组颜色时，检查中等明度、低色度区域是否覆盖大部分画面，并判断偏色方向是否一致。只有可信的大色块才提升为主体，小亮点可以放进备选。纯灰、透明、置信度不足时保留原外观。不要简单地降低所有饱和度门槛。
2. **用建议强度做小步验证。** 在已选主色附近，按不透明度累计 Oklab 颜色，计算各主色的色度，再按面积加权。B 只将它映射为可选的浓淡建议，沿用现有文件字段。保留用户手调的强度和浅深独立配置。这个方案无法修复意外的粉紫色。
3. **把保留原调作为质量目标。** C 在主色附近保留有代表性的明度和色度，单一色系尝试分开亮暗部分。为深浅键盘分别约束明度，超出 sRGB 时保持色相方向并逐步收小色度，在 Oklab 中取两色中点。沿用玻璃高光和现有着色器。只在选图时计算。低饱和保护和 C 要一起验证，否则仍可能把一小块红色放大为整张键盘。
4. **兼容已有主题。** 当前 [ThemeFile](../app/src/main/java/io/github/wetypeglass/ThemeFile.java) 和 [ColorRamp](../app/src/main/java/io/github/wetypeglass/ColorRamp.java) 无法无损保存 C 的独立色度和明度。保留旧主题和手动双色的原有渲染。若要保存 C，建议新增明确版本的可选色点字段，并同步预览、键盘、气泡、分享图、最近、收藏、撤销和导入导出。只保存配色值，不保存图片、路径或 URI。
5. **稍后才考虑自动多色。** 蓝橙绿三色对照中，三个方案都漏掉第三种绿。先给出可替换的候选，确有第三组足够分离、覆盖稳定的颜色时再提供三色。优先检验中性色、偏白背景、暗景、人物、微小主体和用户是否喜欢，避免固定补满四个色点。

### 保护弱色的补充实验

这是一项单独实验，未把结果混入之前 26 组对照。低色度区域按可见度加权后至少覆盖整图 70%，原型取 Oklab 明度 0.32–0.89、色度不高于 0.055。它在颜色平面上检查单一方向的一致性，或两侧各占至少 20% 的两种颜色。阈值是实验假设。

- 6 类合成场景、7 档独立 RGB 噪声，每档 100 次，共 4,200 次。灰蓝配红标的 700 次都找回了大面积底色。纯灰和灰阶渐变的 1,400 次都没有触发新增规则。原版对「浅紫灰与中灰」在最强噪声档仍会接受 100/100 次，新增规则没有解决这个边界。
- 另用 12 种色相、3 档明度、3 种点缀面积、3 档噪声和 5 档色度，共 1,620 次。三档有色底的 972 次都找到底色，与生成底色的 Oklab 色相角相差不超过 10°。零色度及极低色度的 648 次没有触发单色保护。它们只说明新增规则的选择行为，不能据此承诺任意照片的表现。
- 低色度与灰色之间的边界、小面积主体是否应该突出仍然依赖用户意图。需要在真实的柔和照片、带水印壁纸、夜景和插画上盲选，并记录失误案例。不可将调试样本当作独立用户验收。

## 验证范围与复测

主对照使用同一张 1080 × 856 空键盘底图和项目 [材质测试](../tests/material_test.py) 的实际 AGSL，浅深分别在中性背景上合成。共得到 134 个有效渲染结果，另有 6 张红标诊断图。原算法不接受的样本明确显示未生成。主对照对每个字母比较字形核心和同键键面的相对亮度中位数，取 26 个键以及全部有效样本的最小比值。浅色 15.74，深色 5.90。该值只用于固定底图的离线比较，不覆盖笔画边缘、真实应用背景、九键、候选栏或其他材质。

运行了现有 ImagePaletteTest、ImageDraftTest、GlassStyleTest、ColorRampTest，均通过，未改动测试。取色、草稿和样式三类的 javap 指令与本地 2.7.0-dev 构建输入一致。交互页检查 320、390、768、1280 像素宽度、两种外观和所有样本，包括展开详情、前后切换和图片解码。没有操作手机或发布版本，所有图片取色均在本机完成。

本地复测资料保存在 `dist/palette-study/`，源码与固定输入清单在 `lab/`，上游实现及中间数据在 `.build/palette-research/`。这些目录不参与应用构建。查看 `index.html` 切换样本，`accent.html` 单独展示低饱和底色实验。原始数据见 `agreement.csv`、`results.csv`、`render.csv`、`stress.csv` 和 `rotation.csv`。
