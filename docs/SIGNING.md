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

开发版与正式版共用包名，签名不同。开发机继续使用原开发签名即可覆盖升级。已安装开发版的用户如要迁移到正式版，需先记录外观设置，卸载雾光，安装正式 APK，重新启用模块并只勾选微信输入法。保留微信输入法本体和数据。
