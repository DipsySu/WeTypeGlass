#requires -Version 7.0
[CmdletBinding()]
param(
    [string] $Stage = (Join-Path $PSScriptRoot '../dist/lsposed'),
    [string] $Sdk,
    [string] $BuildTools = '36.0.0'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. "$PSScriptRoot/lsp-common.ps1"
$root = Split-Path -Parent $PSScriptRoot
$plan = Get-LspPlan
$inputs = Get-LspInputs $plan
$stage = (Resolve-Path -LiteralPath $Stage).Path
if ((Get-Item -Force -LiteralPath $stage).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Stage is a link.' }
$entries = @(Get-ChildItem -LiteralPath $stage -Recurse -Force)
$expected = @($inputs.Keys) + @('metadata.json','repo','repo/screenshots','release')
if ($entries.Count -ne $expected.Count) { throw 'Unexpected number of staged files or directories.' }
foreach ($item in $entries) {
    $relative = [IO.Path]::GetRelativePath($stage,$item.FullName).Replace('\','/')
    if ($relative -cnotin $expected -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Unlisted path or link in the public release folder.'
    }
}
$meta = Get-Content -LiteralPath "$stage/metadata.json" -Raw -Encoding utf8 | ConvertFrom-Json -AsHashtable
foreach ($field in $plan.Keys) {
    if ($meta[$field] -cne $plan[$field]) { throw "Mismatched release field: $field" }
}
foreach ($path in $inputs.Keys) {
    $file = Join-Path $stage $path
    $src = Join-Path $root $inputs[$path]
    if ((Get-Item -LiteralPath $file).Length -eq 0) { throw "Empty file: $path" }
    if ($path -eq 'repo/README.md') {
        $md = Get-Content -LiteralPath $file -Raw -Encoding utf8
        if ($md -cne (Get-PublicReadme $src) -or !$md.Contains($plan.packageName)) { throw 'Listing does not match the current project.' }
        foreach ($match in [regex]::Matches($md,'(?:\(|src=")\./([^"\)]+)')) {
            if ("repo/$($match.Groups[1].Value)" -cnotin $inputs.Keys) { throw 'Broken local README link.' }
        }
    } elseif ((Get-FileHash -LiteralPath $file).Hash -cne (Get-FileHash -LiteralPath $src).Hash) {
        throw "Stale or modified staged file: $path"
    }
    if ($path -match '\.md$|/SUMMARY$') {
        $body = Get-Content -LiteralPath $file -Raw -Encoding utf8
        if ($body -match 'op://|[A-Za-z]:[\\/](?:Users|code|lib)[\\/]|BEGIN [A-Z ]*PRIVATE KEY|signing\.local\.json') {
            throw "Private project reference in $path"
        }
    }
}

$apk = Join-Path $stage "release/$($plan.apk)"
$sha = (Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
if ($meta.sha256 -cne $sha -or (Get-Content -LiteralPath "$apk.sha256" -Raw).Trim() -cne "$sha  $($plan.apk)") {
    throw 'APK checksum mismatch.'
}
if (!$Sdk) {
    $adb = Get-Command adb.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    $fromAdb = if ($adb) { Split-Path (Split-Path $adb.Source) }
    $Sdk = @($env:ANDROID_HOME,$env:ANDROID_SDK_ROOT,$fromAdb,"$env:LOCALAPPDATA\Android\Sdk") |
        Where-Object { $_ -and (Test-Path -LiteralPath "$_\build-tools\$BuildTools\aapt2.exe") } | Select-Object -First 1
}
if (!$Sdk) { throw 'Android SDK not found.' }
$bin = Join-Path $Sdk "build-tools/$BuildTools"
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$certs = & $java '-Duser.language=en' -jar "$bin/lib/apksigner.jar" verify --print-certs $apk
if ($LASTEXITCODE -or @($certs -match '^Signer #\d+ certificate SHA-256 digest:').Count -ne 1 -or
        !($certs -match "^Signer #1 certificate SHA-256 digest: $($plan.certificateSha256)$")) {
    throw 'APK is unsigned or signed by a different key.'
}
& "$bin/zipalign.exe" -c 4 $apk
if ($LASTEXITCODE) { throw 'APK alignment failed.' }
$badging = & "$bin/aapt2.exe" dump badging $apk
if ($LASTEXITCODE -or !$badging[0].StartsWith("package: name='$($plan.packageName)' versionCode='$($plan.versionCode)' versionName='$($plan.versionName)'") -or
        $badging -cnotcontains "application-label:'微信键盘·雾光'") { throw 'APK identity or version mismatch.' }
$tree = (& "$bin/aapt2.exe" dump xmltree --file AndroidManifest.xml $apk) -join [Environment]::NewLine
if ($LASTEXITCODE -or $tree -match 'android.intent.category.LAUNCHER' -or
        $tree -notmatch 'android:exported\([^)]+\)=false' -or
        $tree -match '"xposedmodule"') { throw 'Unexpected module manifest.' }
Assert-LspPermissions $tree $plan.packageName
foreach ($item in @('de.robv.android.xposed.category.MODULE_SETTINGS','io.github.wetypeglass.SettingsActivity',
        'io.github.wetypeglass.GlassApp','io.github.libxposed.service.XposedProvider',
        "$($plan.packageName).XposedService",'io.github.wetypeglass.StyleProvider',
        "$($plan.packageName).style",'/theme')) {
    if (!$tree.Contains('"' + $item + '"')) { throw "Missing manifest entry: $item" }
}

$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    if ($zip.GetEntry('assets/xposed_init') -ne $null) { throw 'Legacy assets/xposed_init must not exist.' }
    $entry = [IO.StreamReader]::new($zip.GetEntry('META-INF/xposed/java_init.list').Open())
    try { $hook = $entry.ReadToEnd().Trim() } finally { $entry.Dispose() }
    if ($hook -cne 'io.github.wetypeglass.GlassHook') { throw 'Unexpected module entry.' }
    $propReader = [IO.StreamReader]::new($zip.GetEntry('META-INF/xposed/module.prop').Open())
    try { $prop = $propReader.ReadToEnd() } finally { $propReader.Dispose() }
    if ($prop -notmatch 'minApiVersion=102' -or $prop -notmatch 'targetApiVersion=102' -or $prop -notmatch 'autoHotReload=true') {
        throw 'Unexpected META-INF/xposed/module.prop.'
    }
    $scopeReader = [IO.StreamReader]::new($zip.GetEntry('META-INF/xposed/scope.list').Open())
    try { $scope = $scopeReader.ReadToEnd().Trim() } finally { $scopeReader.Dispose() }
    if ($scope -cne 'com.tencent.wetype') { throw 'Check WeType scope.list.' }
    $stream = [IO.StreamReader]::new($zip.GetEntry('classes.dex').Open(), [Text.Encoding]::ASCII)
    try { $dex = $stream.ReadToEnd() } finally { $stream.Dispose() }
    if (!$dex.Contains("content://$($plan.packageName).style/theme") -or $dex.Contains('content://io.github.wetypeglass.style/theme')) {
        throw 'Wrong settings channel in the IME.'
    }
    foreach ($type in 'SettingsActivity','StyleProvider','GlassHook','GlassApp') {
        if (!$dex.Contains("Lio/github/wetypeglass/$type;")) { throw "Missing $type in APK." }
    }
    if (!$dex.Contains('Lio/github/libxposed/service/XposedProvider;')) { throw 'Missing XposedProvider in APK.' }
    if ($dex.Contains('Lio/github/libxposed/api/') -or $dex.Contains('Lde/robv/android/xposed/')) {
        throw 'Unexpected Xposed API bundled in DEX.'
    }
} finally { $zip.Dispose() }
Write-Host "Verified $($plan.packageName) $($plan.tag) | $sha"
