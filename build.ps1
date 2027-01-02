#requires -Version 7.0
# Windows: pwsh -NoProfile -File .\build.ps1
# SDK platform 36, build-tools 36.0.0, JDK 17 or newer.
[CmdletBinding()]
param(
    [string] $Sdk,
    [string] $BuildTools = '36.0.0',
    [string] $Jdk = $env:JAVA_HOME,
    [switch] $RunTests,
    [switch] $SkipSkia,
    [string] $Python = 'python.exe',
    [switch] $Release,
    [switch] $LocalReleaseId,
    [switch] $OnePassword,
    [string] $SigningConfig,
    [string] $KeyStore,
    [string] $KeyAlias,
    [string] $KeyStorePasswordEnv
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Invoke-BuildTool([string] $Program, [string[]] $Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}

function ConvertTo-JavaStringLiteral([string] $Text) {
    $escaped = $Text.Replace('\', '\\').Replace('"', '\"').Replace("`r", '').Replace("`n", "\n`"`n            + `"")
    return '"' + $escaped + '"'
}

function Get-MavenAarClassesJar([string] $Artifact, [string] $Version, [string] $ExpectedSha256,
        [string] $DepsDir, [string] $WorkDir) {
    $aar = Join-Path $DepsDir "$Artifact-$Version.aar"
    $jarOut = Join-Path $DepsDir "$Artifact-$Version-classes.jar"
    if (!(Test-Path -LiteralPath $aar -PathType Leaf)) {
        $url = "https://repo1.maven.org/maven2/io/github/libxposed/$Artifact/$Version/$Artifact-$Version.aar"
        $tmp = Join-Path $WorkDir "$Artifact-$Version.aar"
        Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $tmp -TimeoutSec 60
        if ((Get-FileHash -LiteralPath $tmp -Algorithm SHA256).Hash -cne $ExpectedSha256) {
            throw "libxposed $Artifact-$Version AAR hash mismatch."
        }
        Copy-Item -LiteralPath $tmp -Destination $aar
    }
    if ((Get-FileHash -LiteralPath $aar -Algorithm SHA256).Hash -cne $ExpectedSha256) {
        throw "Unexpected libxposed $Artifact-$Version AAR at $aar"
    }
    if (!(Test-Path -LiteralPath $jarOut -PathType Leaf)) {
        $zip = [IO.Compression.ZipFile]::OpenRead($aar)
        try {
            $entry = $zip.GetEntry('classes.jar')
            if (!$entry) { throw "Missing classes.jar inside $aar" }
            $inStream = $entry.Open()
            try {
                $outStream = [IO.File]::Create($jarOut)
                try { $inStream.CopyTo($outStream) } finally { $outStream.Dispose() }
            } finally { $inStream.Dispose() }
        } finally { $zip.Dispose() }
    }
    return $jarOut
}

function Write-ShaderSources([string] $ShaderDir, [string] $OutFile) {
    $field = (Get-Content -LiteralPath (Join-Path $ShaderDir 'palette_field.agsl') -Raw -Encoding utf8).Replace("`r`n", "`n")
    $sheet = (Get-Content -LiteralPath (Join-Path $ShaderDir 'glass_sheet.agsl') -Raw -Encoding utf8).Replace("`r`n", "`n")
    $bubble = (Get-Content -LiteralPath (Join-Path $ShaderDir 'key_bubble.agsl') -Raw -Encoding utf8).Replace("`r`n", "`n")
    $plate = (Get-Content -LiteralPath (Join-Path $ShaderDir 'plate_backdrop.agsl') -Raw -Encoding utf8).Replace("`r`n", "`n")
    $marker = '// @include palette_field.agsl'
    if (!$sheet.Contains($marker) -or !$bubble.Contains($marker) -or !$plate.Contains($marker)) {
        throw 'AGSL shader missing palette_field include marker.'
    }
    $sheetFull = $sheet.Replace($marker, $field)
    $bubbleFull = $bubble.Replace($marker, $field)
    $plateFull = $plate.Replace($marker, $field)
    $java = @"
package io.github.wetypeglass;

/** 编译期由 assets/shaders/*.agsl 生成的着色器常量。 */
final class ShaderSources {
    private ShaderSources() {}

    static final String GLASS_SHEET = $(ConvertTo-JavaStringLiteral $sheetFull);

    static final String KEY_BUBBLE = $(ConvertTo-JavaStringLiteral $bubbleFull);

    static final String PLATE_BACKDROP = $(ConvertTo-JavaStringLiteral $plateFull);
}
"@
    Set-Content -LiteralPath $OutFile -Value $java -Encoding utf8
}

if (!$IsWindows) { throw 'This build uses the Windows Android SDK tools.' }
if ($OnePassword -and (!$Release -or $KeyStore -or $KeyAlias)) {
    throw 'Use -Release -OnePassword without -KeyStore or -KeyAlias.'
}
if ($SigningConfig -and !$OnePassword) { throw '-SigningConfig requires -OnePassword.' }
if ($Release -and !$OnePassword -and (!$KeyStore -or !$KeyAlias)) {
    throw 'Release requires -KeyStore and -KeyAlias. No development key will be used.'
}
if (!$Release -and ($KeyStore -or $KeyAlias)) {
    throw 'Specify -Release to use a release key.'
}
if ($KeyStorePasswordEnv) {
    if (!$KeyStore) { throw '-KeyStorePasswordEnv requires -Release -KeyStore.' }
    if ($KeyStorePasswordEnv -cnotmatch '^[A-Za-z_][A-Za-z0-9_]*$' -or
            ![Environment]::GetEnvironmentVariable($KeyStorePasswordEnv)) {
        throw '-KeyStorePasswordEnv must name a non-empty environment variable.'
    }
}
if (!$Sdk) {
    $adbCommand = Get-Command adb.exe -CommandType Application -ErrorAction SilentlyContinue |
        Select-Object -First 1
    $fromAdb = if ($adbCommand) { Split-Path -Parent (Split-Path -Parent $adbCommand.Source) }
    $Sdk = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, $fromAdb, "$env:LOCALAPPDATA\Android\Sdk") |
        Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'platforms\android-36\android.jar')) } |
        Select-Object -First 1
}
if (!$Sdk) { throw 'Android SDK 36 missing. Pass -Sdk <path>.' }
if (!$Jdk) { $Jdk = Split-Path (Split-Path (Get-Command javac.exe).Source) }
$bin = Join-Path $Jdk 'bin'
$tools = Join-Path $Sdk "build-tools\$BuildTools"
$platform = Join-Path $Sdk 'platforms\android-36\android.jar'
$app = Join-Path $PSScriptRoot 'app\src\main'
$manifest = [xml](Get-Content -LiteralPath "$app\AndroidManifest.xml" -Raw -Encoding utf8)
$android = 'http://schemas.android.com/apk/res/android'
$releaseId = $manifest.manifest.GetAttribute('package')
$xposedProvider = $manifest.manifest.application.provider | Where-Object { $_.GetAttribute('name', $android) -ceq 'io.github.libxposed.service.XposedProvider' }
$styleProvider = $manifest.manifest.application.provider | Where-Object { $_.GetAttribute('name', $android) -ceq 'io.github.wetypeglass.StyleProvider' }
$shareProvider = $manifest.manifest.application.provider | Where-Object { $_.GetAttribute('name', $android) -ceq 'io.github.wetypeglass.ThemeShareProvider' }
if ($releaseId -cne 'io.github.dipsysu.wetypeglass' -or
        !$xposedProvider -or $xposedProvider.GetAttribute('authorities', $android) -cne "$releaseId.XposedService" -or
        !$styleProvider -or $styleProvider.GetAttribute('authorities', $android) -cne "$releaseId.style" -or
        !$shareProvider -or $shareProvider.GetAttribute('authorities', $android) -cne "$releaseId.share") {
    throw 'Unexpected release application ID or provider authority.'
}
$applicationId = if ($Release -or $LocalReleaseId) { $releaseId } else { 'io.github.wetypeglass' }
$authority = "$applicationId.style"
$manifest.manifest.SetAttribute('package', $applicationId)
if (!$Release -and !$LocalReleaseId) {
    $null = $manifest.manifest.application.SetAttribute('label', $android, '微信键盘·雾光（开发版）')
    $null = $xposedProvider.SetAttribute('authorities', $android, "$applicationId.XposedService")
    $null = $styleProvider.SetAttribute('authorities', $android, $authority)
    $null = $shareProvider.SetAttribute('authorities', $android, "$applicationId.share")
}
$version = $manifest.manifest.GetAttribute('versionName', $android)
if ($version -notmatch '^\d+\.\d+\.\d+([.-][A-Za-z0-9.-]+)?$') { throw 'Invalid manifest versionName.' }
$xposedMetaDir = "$app\resources\META-INF\xposed"
foreach ($req in 'module.prop', 'java_init.list', 'scope.list') {
    if (!(Test-Path -LiteralPath (Join-Path $xposedMetaDir $req) -PathType Leaf)) {
        throw "Missing libxposed API 102 metadata file: META-INF/xposed/$req"
    }
}
$entry = (Get-Content -LiteralPath "$xposedMetaDir\java_init.list" -Raw -Encoding utf8).Trim().Replace('.', '/')
$src = @(Get-ChildItem -LiteralPath "$app\java" -Recurse -File -Filter '*.java' | ForEach-Object { $_.FullName })
if (!$src.Count) { throw 'Module Java source not found.' }
foreach ($path in @("$bin\javac.exe", "$bin\java.exe", "$bin\keytool.exe", "$bin\jar.exe",
        "$tools\aapt2.exe", "$tools\zipalign.exe", "$tools\lib\d8.jar", "$tools\lib\apksigner.jar",
        "$tools\dexdump.exe", $platform)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing build prerequisite: $path" }
}

$cache = Join-Path $PSScriptRoot '.build'
$dist = Join-Path $PSScriptRoot 'dist'
$work = Join-Path $cache ('compile-' + [guid]::NewGuid().ToString('N'))
$keyDir = Join-Path $env:LOCALAPPDATA 'WeTypeGlass\signing'
$devKey = Join-Path $keyDir 'development.p12'
if ($Release) {
    $dist = Join-Path $dist 'release'
    $apk = Join-Path $dist "WeTypeGlass-$version.apk"
    if ($OnePassword) {
        . "$PSScriptRoot\scripts\signing.ps1"
        if (!$SigningConfig) { $SigningConfig = Join-Path $keyDir 'signing.local.json' }
        $vaultConfig = Read-SigningReferences -Path $SigningConfig
        $op = Find-OnePasswordCli
    } else {
        $key = (Resolve-Path -LiteralPath $KeyStore).Path
        if (!(Test-Path -LiteralPath $key -PathType Leaf) -or $key -eq $devKey -or
                $key.StartsWith("$PSScriptRoot\", [StringComparison]::OrdinalIgnoreCase)) {
            throw 'Use a separate release keystore outside this repository.'
        }
        $signer = @('--ks', $key, '--ks-key-alias', $KeyAlias)
        if ($KeyStorePasswordEnv) { $signer += @('--ks-pass', "env:$KeyStorePasswordEnv") }
    }
} else {
    $key = $devKey
    $apk = Join-Path $dist 'WeTypeGlass.apk'
    $signer = @('--ks', $key, '--ks-key-alias', 'wetypeglass-dev', '--ks-pass', 'pass:android')
}
New-Item -ItemType Directory -Force -Path "$cache\deps", "$work\classes", "$work\dex", "$work\gen", $dist | Out-Null

try {
    if ($RunTests) {
        $tests = Join-Path $PSScriptRoot 'tests'
        & "$tests\ManifestPermissionsTest.ps1"
        $testClasses = New-Item -ItemType Directory -Path "$work\test-classes"
        Invoke-BuildTool "$bin\javac.exe" @('--release', '17', '-proc:none', '-encoding', 'UTF-8',
            '-classpath', $platform, '-d', $testClasses.FullName,
            "$app\java\io\github\wetypeglass\EditorTone.java", "$tests\EditorToneTest.java",
            "$app\java\io\github\wetypeglass\Optics.java",
            "$app\java\io\github\wetypeglass\GlassStyle.java", "$tests\GlassStyleTest.java",
            "$app\java\io\github\wetypeglass\ThemeFormatException.java",
            "$app\java\io\github\wetypeglass\ThemeCodec.java",
            "$app\java\io\github\wetypeglass\ThemeSettings.java", "$tests\ThemeSettingsTest.java",
            "$app\java\io\github\wetypeglass\LegacyPrefsXml.java",
            "$app\java\io\github\wetypeglass\ThemeLibrary.java", "$tests\ThemeLibraryTest.java",
            "$app\java\io\github\wetypeglass\CuratedThemes.java", "$tests\CuratedThemesTest.java",
            "$app\java\io\github\wetypeglass\ThemeFile.java", "$tests\ThemeFileTest.java", "$tests\GalleryTest.java",
            "$app\java\io\github\wetypeglass\TiltFilter.java", "$tests\TiltFilterTest.java",
            "$app\java\io\github\wetypeglass\StudioState.java", "$tests\StudioStateTest.java",
            "$app\java\io\github\wetypeglass\DayCycle.java", "$tests\DayCycleTest.java",
            "$app\java\io\github\wetypeglass\StudioHistory.java", "$tests\StudioHistoryTest.java",
            "$app\java\io\github\wetypeglass\StudioSave.java", "$tests\StudioSaveTest.java",
            "$app\java\io\github\wetypeglass\PressMotion.java", "$tests\PressMotionTest.java",
            "$app\java\io\github\wetypeglass\PanelMotion.java", "$tests\PanelMotionTest.java",
            "$app\java\io\github\wetypeglass\GlassStatus.java", "$tests\GlassStatusTest.java",
            "$tests\stubs\android\graphics\Rect.java",
            "$app\java\io\github\wetypeglass\KeySpec.java",
            "$app\java\io\github\wetypeglass\KeyLayoutMap.java",
            "$app\java\io\github\wetypeglass\SelfDrawSchema.java", "$tests\DynamicDeHardcodeTest.java",
            "$app\java\io\github\wetypeglass\ImeSurface.java", "$tests\ImeSurfaceTest.java")
        Invoke-BuildTool "$bin\java.exe" @('-cp', "$($testClasses.FullName);$platform",
            'io.github.wetypeglass.EditorToneTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.GlassStyleTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.ThemeSettingsTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', "$($testClasses.FullName);$platform", 'io.github.wetypeglass.ThemeLibraryTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.CuratedThemesTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.ThemeFileTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.GalleryTest', "$PSScriptRoot\gallery")
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.TiltFilterTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.StudioStateTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.DayCycleTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.StudioHistoryTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.StudioSaveTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.PressMotionTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.PanelMotionTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', $testClasses.FullName, 'io.github.wetypeglass.GlassStatusTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', "$($testClasses.FullName);$platform", 'io.github.wetypeglass.DynamicDeHardcodeTest')
        Invoke-BuildTool "$bin\java.exe" @('-cp', "$($testClasses.FullName);$platform", 'io.github.wetypeglass.ImeSurfaceTest')
        if ($SkipSkia) {
            Write-Warning 'Skipped material_test.py (-SkipSkia). Run without -SkipSkia in CI or a Skia environment.'
        } else {
            Invoke-BuildTool $Python @('-B', "$tests\material_test.py")
        }
    }

    $depsDir = Join-Path $cache 'deps'
    $apiJar = Get-MavenAarClassesJar -Artifact 'api' -Version '102.0.0' `
        -ExpectedSha256 '423484A6E1807E7A423C4B88FCD8176D104318259D91791877FED88FE91479D0' `
        -DepsDir $depsDir -WorkDir $work
    $serviceJar = Get-MavenAarClassesJar -Artifact 'service' -Version '102.0.0' `
        -ExpectedSha256 'A665E4AF4638924047F5D5CB610553E15BC2C0EA2CE64A27AFB6DEE257FF014C' `
        -DepsDir $depsDir -WorkDir $work
    $interfaceJar = Get-MavenAarClassesJar -Artifact 'interface' -Version '102.0.0' `
        -ExpectedSha256 '4E0B76D6050BE1D3DC0D35525180AD7D9B60A47FD8D8FE1D18C2BDC840BE9DDB' `
        -DepsDir $depsDir -WorkDir $work

    $manifest.Save("$work\AndroidManifest.xml")
    $versionCode = [int] $manifest.manifest.GetAttribute('versionCode', $android)
    "package io.github.wetypeglass; final class ModuleIdentity { static final String PACKAGE = `"$applicationId`"; static final String AUTHORITY = `"$authority`"; static final int VERSION_CODE = $versionCode; }" |
        Set-Content -LiteralPath "$work\gen\ModuleIdentity.java" -Encoding utf8
    Write-ShaderSources -ShaderDir "$app\assets\shaders" -OutFile "$work\gen\ShaderSources.java"

    Invoke-BuildTool "$tools\aapt2.exe" @('compile', '--dir', "$app\res", '-o', "$work\res.zip")
    Invoke-BuildTool "$tools\aapt2.exe" @('link', '-o', "$work\module.apk", '-I', $platform,
        '--manifest', "$work\AndroidManifest.xml", '-A', "$app\assets", '--java', "$work\gen", "$work\res.zip")
    $src += @(Get-ChildItem -LiteralPath "$work\gen" -Recurse -File -Filter '*.java' | ForEach-Object { $_.FullName })
    Invoke-BuildTool "$bin\javac.exe" (@('--release', '17', '-proc:none', '-encoding', 'UTF-8',
        '-classpath', "$platform;$apiJar;$serviceJar;$interfaceJar", '-d', "$work\classes") + $src)
    Invoke-BuildTool "$bin\jar.exe" @('--create', '--file', "$work\module.jar", '--no-manifest', '-C', "$work\classes", '.')
    # api-102 为 compileOnly（仅通过 --classpath 提供），service-102 与 interface-102 随模块打包入 DEX。
    Invoke-BuildTool "$bin\java.exe" @('-cp', "$tools\lib\d8.jar", 'com.android.tools.r8.D8',
        '--release', '--min-api', '33', '--lib', $platform, '--classpath', $apiJar,
        '--output', "$work\dex", "$work\module.jar", $serviceJar, $interfaceJar)
    $types = @(& "$tools\dexdump.exe" "$work\dex\classes.dex" | Select-String 'Class descriptor')
    if ($LASTEXITCODE -ne 0 -or !($types -match "L$entry;")) { throw 'Missing libxposed entry in DEX.' }
    if (!($types -match 'Lio/github/libxposed/service/XposedProvider;')) { throw 'Missing libxposed XposedProvider in DEX.' }
    if ($types -match 'Lio/github/libxposed/api/') { throw 'libxposed API bundled into DEX by mistake.' }
    if ($types -match 'Lde/robv/android/xposed/') { throw 'Legacy Xposed API bundled by mistake.' }
    $dexText = [Text.Encoding]::ASCII.GetString([IO.File]::ReadAllBytes("$work\dex\classes.dex"))
    if (!$dexText.Contains("content://$authority/theme")) { throw 'Wrong style authority in DEX.' }
    Invoke-BuildTool "$bin\jar.exe" @('--update', '--file', "$work\module.apk",
        '--no-compress', '-C', "$work\dex", 'classes.dex')
    Invoke-BuildTool "$bin\jar.exe" @('--update', '--file', "$work\module.apk",
        '--no-compress', '-C', "$app\resources", 'META-INF/xposed')
    Invoke-BuildTool "$tools\zipalign.exe" @('-f', '4', "$work\module.apk", "$work\aligned.apk")

    if (!$Release -and !(Test-Path -LiteralPath $key)) {
        New-Item -ItemType Directory -Force -Path $keyDir | Out-Null
        Invoke-BuildTool "$bin\keytool.exe" @('-genkeypair', '-storetype', 'PKCS12', '-keystore', $key,
            '-storepass', 'android', '-keypass', 'android', '-alias', 'wetypeglass-dev', '-keyalg', 'RSA',
            '-keysize', '3072', '-validity', '10000', '-dname', 'CN=WeTypeGlass Local Development')
    }
    if ($OnePassword) {
        Invoke-VaultSigning -Config $vaultConfig -Op $op -Java "$bin\java.exe" -Jar "$tools\lib\apksigner.jar" -Work $work
    } else {
        Invoke-BuildTool "$bin\java.exe" (@('-jar', "$tools\lib\apksigner.jar", 'sign') + $signer +
            @('--v4-signing-enabled', 'false', '--out', "$work\signed.apk", "$work\aligned.apk"))
    }
    Invoke-BuildTool "$bin\java.exe" @('-jar', "$tools\lib\apksigner.jar", 'verify', '--verbose', "$work\signed.apk")
    Invoke-BuildTool "$tools\zipalign.exe" @('-c', '4', "$work\signed.apk")
    $info = & "$tools\aapt2.exe" dump badging "$work\signed.apk"
    if ($LASTEXITCODE -or !($info -like "package: name='$applicationId' *")) {
        throw 'Signed APK application ID mismatch.'
    }
    Write-Host "Application ID: $applicationId"
    Copy-Item -LiteralPath "$work\signed.apk" -Destination $apk -Force
    $hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
    if ($Release) {
        "$($hash.ToLowerInvariant())  $(Split-Path -Leaf $apk)" |
            Set-Content -LiteralPath "$apk.sha256" -Encoding ascii
    } else {
        Write-Host 'Local development signature. For a public build use -Release.'
    }
    Write-Host "APK: $apk"
    Write-Host "SHA256: $hash"
} finally {
    $full = (Resolve-Path -LiteralPath $work).Path
    if ((Split-Path -Parent $full) -eq (Resolve-Path -LiteralPath $cache).Path -and
            (Split-Path -Leaf $full) -match '^compile-[0-9a-f]{32}$') {
        Remove-Item -LiteralPath $full -Recurse -Force
    }
}
