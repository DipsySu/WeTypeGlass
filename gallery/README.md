# 雾光主题画廊

这里收集可以直接导入「雾光」的主题搭配。每套主题同时包含浅色和深色键盘，下载 `.wtg` 文件后可先预览，再决定应用或收藏。

## 精选主题

首批六套是内置精选，分别展示雾光的渐变、材质与光影组合。社区投稿单独收录。

| 主题 | 预览 | 风格 | 导入文件 |
| --- | --- | --- | --- |
| 月白 | [<img src="images/moon.jpg" alt="月白主题预览" width="220">](images/moon.jpg) | 极简、微冷、通透 | [v2](themes/v2/moon.wtg) · [v1（2.5.x）](themes/moon.wtg) |
| 黑曜 | [<img src="images/obsidian.jpg" alt="黑曜主题预览" width="220">](images/obsidian.jpg) | 深黑、克制、低反光 | [v2](themes/v2/obsidian.wtg) · [v1（2.5.x）](themes/obsidian.wtg) |
| 极昼 | [<img src="images/polar.jpg" alt="极昼主题预览" width="220">](images/polar.jpg) | 冰蓝、水晶、晨光 | [v2](themes/v2/polar.wtg) · [v1（2.5.x）](themes/polar.wtg) |
| 晚霞 | [<img src="images/sunset.jpg" alt="晚霞主题预览" width="220">](images/sunset.jpg) | 暖橙、粉紫、珍珠 | [v2](themes/v2/sunset.wtg) · [v1（2.5.x）](themes/sunset.wtg) |
| 深海 | [<img src="images/ocean.jpg" alt="深海主题预览" width="220">](images/ocean.jpg) | 深青、墨蓝、轻微折射 | [v2](themes/v2/ocean.wtg) · [v1（2.5.x）](themes/ocean.wtg) |
| 琥珀 | [<img src="images/amber.jpg" alt="琥珀主题预览" width="220">](images/amber.jpg) | 暖棕、烟熏、电影感 | [v2](themes/v2/amber.wtg) · [v1（2.5.x）](themes/amber.wtg) |

## 导入和收藏

1. 打开上表中的文件链接，用 GitHub 的 Download raw file 将原始 `.wtg` 文件保存到手机。
2. 打开雾光，在「主题」页底部点「导入主题」，选择刚下载的文件。
3. 在导入预览里切换浅色和深色，选择「应用主题」或「仅收藏」。关闭预览会保留当前配置。

主题文件只保存主题名称和键盘外观参数，包括深浅两套配色、材质、光影、圆角和按压反馈。它不包含输入内容、候选词、设备信息、编辑历史或主题收藏列表。

## 社区投稿

欢迎通过 Pull Request 投稿你本地导出的主题。请新建一个目录，并一次提交主题文件和预览卡片。

```
gallery/community/<GitHub-id>/<slug>.wtg
gallery/community/<GitHub-id>/<slug>.png
```

也可以使用 `.jpg` 预览卡片。`<slug>` 使用小写英文、数字和连字符，例如 `summer-rain`。预览图建议裁成键盘区域，避免包含聊天内容、联系人、通知或其他个人信息。投稿说明请写明主题名、一句视觉描述和预览时使用的浅色或深色模式。

提交前请用雾光重新导入 `.wtg`，确认它能打开预览。仓库测试会验证 `gallery/community/` 下的每个 `.wtg` 是否是可解码的主题文件。画廊只收录主题参数和投稿者选择公开的预览卡片。

## 格式与兼容性

`.wtg` 是 UTF-8 文本格式，包含格式版本、主题名和完整外观参数。请使用雾光本地导出生成文件，避免手改参数。

- **v2（具名 JSON）**：新版雾光默认导出格式，最大 8 KiB。
- **v1（`WeTypeGlass/1`）**：旧版（2.5.x）格式，最大 4 KiB，新版保持只读导入兼容；画廊保留 `themes/*.wtg` 供旧版客户端继续下载。

若版本不受支持或参数无效，雾光会保留当前外观和已有收藏。
