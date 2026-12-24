# 用 1Password 签名

普通开发构建不需要安装 1Password。已配置好专用密钥的维护者可在项目根目录运行以下命令。

```powershell
.\build.ps1 -Release -OnePassword
```

核对并批准本机的 1Password 授权请求。构建成功后，`dist/release/` 中会出现带版本号的 APK 和同名 `.sha256`。分享 APK 时可一并提供校验文件。不要分享密钥、保险库条目或本地配置。

## 首次配置或迁移电脑

1. 安装 1Password 桌面版与 [1Password CLI](https://developer.1password.com/docs/cli/app-integration/)，在桌面版「设置 → 开发者」中启用 CLI 集成。
2. 为自己的发行渠道准备专用 Android 签名。建议将加密的 PKCS#12 文件作为 `release.p12` 附件、口令作为密码字段，连同别名、包名和公开证书 SHA-256 指纹一起保存在个人保险库。迁移电脑或更新已有发行版时请沿用原条目。妥善保管独立的加密备份，并确认可以恢复。
3. 在仓库外创建引用配置。下面的命令不会覆盖已存在的配置。

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'WeTypeGlass\signing'
$file = Join-Path $dir 'signing.local.json'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
if (!(Test-Path -LiteralPath $file)) {
    Copy-Item -LiteralPath .\scripts\signing.example.json -Destination $file
}
```

4. 在本机编辑该文件，按[模版](../scripts/signing.example.json)填写以下字段。建议通过 1Password 复制密文引用，优先使用稳定的条目 ID。也可通过 `-SigningConfig` 指定另一份本地文件。

| 字段 | 内容 |
| --- | --- |
| `keystoreRef` | 指向加密附件的 `op://` 引用 |
| `passwordRef` | 指向密钥库密码字段的 `op://` 引用 |
| `keyPasswordRef` | 仅当私钥密码不同时添加，格式同上 |
| `keyAlias` | 密钥库内的别名 |
| `certificateSha256` | 正式签名证书的 SHA-256 指纹，64 位十六进制，可带冒号 |

证书指纹应从可信证书或已发布的 APK 独立核对，与 APK 文件自身的 SHA-256 值不同。可用 [apksigner](https://developer.android.com/tools/apksigner) 的 `verify --print-certs` 查看 APK 的签名证书。配置了指纹后，签名不符会中断构建。指纹留空会跳过这项身份核对。

## 构建时的处理

编译和测试完成后，[签名脚本](../scripts/signing.ps1)通过 [op read](https://developer.1password.com/docs/cli/reference/commands/read/) 将加密附件写入仅授予当前用户访问权的临时目录，再用 [op run](https://developer.1password.com/docs/cli/reference/commands/run/) 为签名进程提供临时密码环境变量。脚本在退出签名步骤时清理附件。强制结束进程或断电可能留下临时文件，可检查 `%TEMP%\wetypeglass-sign-*`。请只在可信的本地代码和工具链上使用正式密钥。

## 在 GitHub 上构建

[工作流](../.github/workflows/build.yml)在 Windows 运行器上直接调用 `build.ps1`。

| 触发 | 结果 |
| --- | --- |
| 推送 `main` 或提交 PR | 运行测试，构建开发签名包，保存为 `WeTypeGlass-development` |
| 推送 `版本码-版本名` 标签（如 `8-2.0.0`），或在 Actions 页手动运行 | 测试通过后用正式密钥签名，核对固定的证书指纹，保存为 `WeTypeGlass-release`。推标签时还会在本仓库创建带 APK 和校验文件的 Release |

标签必须与清单中的版本一致，否则正式构建会中断。推标签创建的 Release 以 `distribution/notes/` 里对应版本的说明为正文，缺少说明文件时会中断。手动运行只保存 Actions Artifact，不创建 Release。LSPosed 官方模块仓库不会自动更新，步骤见[发布说明](PUBLISHING.md)。

正式构建读取三个仓库 Secret。在保存有 `release.p12` 的电脑上用 [GitHub CLI](https://cli.github.com/) 设置一次，后两条命令会提示输入，内容不会进入命令历史。

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\signing\wetypeglass-release.p12")) |
    gh secret set RELEASE_KEYSTORE_BASE64 --repo DipsySu/WeTypeGlass
gh secret set RELEASE_KEYSTORE_PASSWORD --repo DipsySu/WeTypeGlass
gh secret set RELEASE_KEY_ALIAS --repo DipsySu/WeTypeGlass
```

这样会在 GitHub 保存一份加密的正式私钥副本。能向仓库推送标签或修改工作流的人都可以让它签名，仓库是公开的，请只授予自己写入权限，合并外部 PR 前仔细检查对工作流和构建脚本的改动。来自 fork 的 PR 读不到这些 Secret。密钥只在正式构建任务的签名步骤中解码到运行器临时目录，步骤结束即删除。测试依赖只安装在另一个不接触密钥的任务里。更换密钥后重新运行以上命令，并更新 [lsp-common.ps1](../scripts/lsp-common.ps1) 中的证书指纹。

本地无人值守构建可用同样的方式传入密码，`-KeyStorePasswordEnv` 的值是环境变量名而不是密码本身。

```powershell
.\build.ps1 -Release -KeyStore "$HOME\signing\wetypeglass-release.p12" -KeyAlias wetypeglass `
    -KeyStorePasswordEnv RELEASE_KEYSTORE_PASSWORD
```

开发版 `io.github.wetypeglass` 和正式版 `io.github.dipsysu.wetypeglass` 各自使用独立的签名、数据和设置地址。开发机保留原 `development.p12` 即可继续覆盖升级。切换版本时先停用旧模块，启用另一版本并只勾选微信输入法，然后重载输入法。两个版本的外观设置需要分别配置。

首次收录前用旧包名生成的正式签名试制包不用于分发。发布脚本会校验正式版包名和独立固定的签名证书指纹。备份开发密钥时请将其与正式密钥分开，恢复后核对证书与已有开发 APK 一致。
