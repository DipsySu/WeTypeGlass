#requires -Version 7.0
# Stage only the listing, release notes, signed APK and checksum. Never publish.
[CmdletBinding()]
param(
    [switch] $Build,
    [string] $Python = 'python.exe'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. "$PSScriptRoot/lsp-common.ps1"
$root = Split-Path -Parent $PSScriptRoot
$plan = Get-LspPlan
$inputs = Get-LspInputs $plan
if ($Build) {
    & "$root/build.ps1" -RunTests -Python $Python -Release -OnePassword
}

$stage = Join-Path $root 'dist/lsposed'
# Keep older versions intact. Refuse to mix or delete an unrelated folder.
if (Test-Path -LiteralPath $stage) {
    $old = Get-Item -LiteralPath $stage -Force
    if ($old.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Unexpected stage link.' }
    if (!(Test-Path -LiteralPath "$stage/metadata.json" -PathType Leaf)) {
        throw 'Unknown staging folder. Review dist/lsposed before staging.'
    }
    $previous = Get-Content -LiteralPath "$stage/metadata.json" -Raw | ConvertFrom-Json
    if ($previous.repository -cne $plan.repository) { throw 'Unexpected existing repository name.' }
}
$dist = (Resolve-Path -LiteralPath "$root/dist").Path
$new = Join-Path $dist ('stage-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path "$new/repo/screenshots", "$new/release" -Force
try {
    foreach ($path in $inputs.Keys) {
        $from = Join-Path $root $inputs[$path]
        $to = Join-Path $new $path
        if ($path -eq 'repo/README.md') {
            Get-PublicReadme $from | Set-Content -LiteralPath $to -Encoding utf8NoBOM -NoNewline
        } else {
            Copy-Item -LiteralPath $from -Destination $to
        }
    }
    $plan.sha256 = (Get-FileHash -LiteralPath "$new/release/$($plan.apk)").Hash.ToLowerInvariant()
    $plan | ConvertTo-Json | Set-Content -LiteralPath "$new/metadata.json" -Encoding utf8NoBOM
    & "$PSScriptRoot/verify-lsp.ps1" -Stage $new
    if (Test-Path -LiteralPath $stage) {
        $source = (Resolve-Path -LiteralPath $stage).Path
        $backup = Join-Path $dist ('prior-listing-' + [guid]::NewGuid().ToString('N'))
        if ($source -ne (Join-Path $dist 'lsposed') -or (Split-Path -Parent $backup) -ne $dist) {
            throw 'Unexpected stage path.'
        }
        [IO.Directory]::Move($source,$backup)
    }
    if ((Split-Path -Parent $new) -ne $dist -or (Split-Path -Leaf $new) -notmatch '^stage-[0-9a-f]{32}$' -or
            $stage -ne (Join-Path $dist 'lsposed')) { throw 'Unexpected output directory.' }
    [IO.Directory]::Move($new,$stage)
    Write-Host "Staged $($plan.tag) in $stage. No online changes."
} finally {
    if (Test-Path -LiteralPath $new) {
        $path = (Resolve-Path -LiteralPath $new).Path
        if ((Split-Path -Parent $path) -eq $dist -and (Split-Path -Leaf $path) -match '^stage-[0-9a-f]{32}$') {
            Remove-Item -LiteralPath $path -Force -Recurse
        }
    }
}
