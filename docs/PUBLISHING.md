# LSPosed 收录与发布

源码在公开仓库 `DipsySu/WeTypeGlass`，推版本标签时由 Actions 在那里创建 Release，见[签名说明](SIGNING.md)。LSPosed 收录的发布目标固定为 `Xposed-Modules-Repo/io.github.dipsysu.wetypeglass`，两边使用同一把正式密钥。不要把源码仓库的 origin 改到这个地址。发布脚本仅在临时目录中操作独立的公开仓库。

## 首次提交前

1. 通过[构建测试](BUILDING.md)和[正式签名配置](SIGNING.md)。正式 APK 应显示「微信键盘·雾光」，推荐作用域仅有微信输入法。开发版使用独立的应用 ID 和设置空间。
2. 复核[介绍](../README.md)、[摘要](../listing/SUMMARY)、[隐私声明](../listing/PRIVACY.md)和四张图片，避免包含真实聊天、剪贴板、账号或私人候选词。
3. 根据 [官方申请说明](https://github.com/Xposed-Modules-Repo/submission#readme)，在 [官方表单](https://modules.lsposed.org/submission/) 提交[申请草稿](../distribution/submission.md)。申请会生成公开 Issue。
4. 接受维护邀请后，在模块仓库的 GitHub 首页编辑 About。LSPosed 会把 Description 显示为模块名，发布前请确认该字段已保存且非空。

当前使用的 Description 为「微信键盘·雾光 · WeTypeGlass｜为微信输入法打造磨砂玻璃键帽，支持动态深浅配色、实时预览与外观自定义（Android 13+）」。

## 在本机准备文件

每次升级都需要增加清单中的版本号，添加对应的 `distribution/notes/版本码-版本名.md`。打包时会核验发布证书指纹、APK 内容、作用域和文件清单。保持正式密钥不变。

公开介绍就是仓库根目录的 README。打包时只把 `src="docs/images/…"` 和 `src="listing/icon.png"` 改成模块仓库里的路径，其余内容原样发布。README 里的图片请沿用这两种 `<img>` 写法，其他链接写完整的 GitHub 地址。写成相对路径的链接和 `![]()` 图片在模块仓库里会失效，其中不以 `./` 开头的，校验脚本拦不下。徽章这类写完整地址的图片不受影响。新增图片时，同步 `scripts/lsp-common.ps1` 和 `scripts/publish-lsp.ps1` 里的文件清单，以及本页提到的图片数和文件数。

```powershell
# 从已有的正式 APK 生成本地发布目录
.\scripts\prepare-lsp.ps1

# 也可在同一次操作中完成测试、1Password 签名和发布目录准备
.\scripts\prepare-lsp.ps1 -Build -Python .\.venv\Scripts\python.exe

# 仅校验及预览，无网络操作
.\scripts\publish-lsp.ps1

# 测试目标仓库、证书信息、额外文件和内容被改动时的拦截逻辑
.\tests\ListingTest.ps1
```

| 本地位置 | 处理方式 |
| --- | --- |
| `dist/lsposed/repo/` | 八个公开文件，包括介绍、隐私说明、摘要、图标、三张截图和配色海报 |
| `dist/lsposed/release/` | APK 及其 SHA-256 校验文件作为 Release 附件，`notes.md` 作为发布正文 |
| `dist/lsposed/metadata.json` | 本地校验依据，不上传 |
| `dist/release/` | 构建产物。请勿将整个目录上传，可能含源码压缩包 |

## 获得维护权限后

正式执行需要 Git 和 [GitHub CLI](https://cli.github.com/)。如未安装，可在 Windows 运行 `winget install --exact --id GitHub.cli`。第一次使用前执行 `gh auth login --hostname github.com`，再用 `gh auth status` 核对账号及权限。Git 本身也应能正常访问 GitHub。

```powershell
# 这条命令会对外发布
.\scripts\publish-lsp.ps1 -Publish
```

脚本会在独立的临时克隆里更新公开文件，再按清单中的版本创建带 APK 和校验文件的 Release。不会强制推送或覆盖同名标签。使用 `-Publish -Draft` 仍会公开介绍和截图，仅将 Release 留作草稿。若上传中断，请先在网页检查是否已有草稿、标签或部分附件，再决定是否继续。

[官方收录条件](https://github.com/Xposed-Modules-Repo#readme)要求非空的仓库简介、格式为 `版本码-版本名` 的标签和至少一份有效的 APK。将附件与正文一起发布。全部满足后，若超过三个工作日仍未展示，再按官方指引反馈。
