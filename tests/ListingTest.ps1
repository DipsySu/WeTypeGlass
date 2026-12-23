#requires -Version 7.0
# Exercise the real preflight on staged artifacts, entirely offline.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = Split-Path -Parent $PSScriptRoot
$source = Join-Path $root 'dist/lsposed'
$verify = Join-Path $root 'scripts/verify-lsp.ps1'
& $verify -Stage $source
$cache = (Resolve-Path -LiteralPath "$root/.build").Path
$test = Join-Path $cache ('listing-test-' + [guid]::NewGuid().ToString('N'))
function Assert-Blocked([string] $reason) {
    try { & $verify -Stage $test }
    catch {
        if ($_.Exception.Message -notlike "*$reason*") { throw }
        return
    }
    throw "Release guard failed: $reason"
}
try {
    Copy-Item -LiteralPath $source -Destination $test -Recurse
    $meta = Get-Content -LiteralPath "$test/metadata.json" -Raw | ConvertFrom-Json
    $meta.repository = 'test/wrong-target'
    $meta | ConvertTo-Json | Set-Content -LiteralPath "$test/metadata.json"
    Assert-Blocked 'repository'
    Copy-Item -LiteralPath "$source/metadata.json" -Destination "$test/metadata.json" -Force
    $meta = Get-Content -LiteralPath "$test/metadata.json" -Raw | ConvertFrom-Json
    $meta.certificateSha256 = '0' * 64
    $meta | ConvertTo-Json | Set-Content -LiteralPath "$test/metadata.json"
    Assert-Blocked 'certificateSha256'
    Copy-Item -LiteralPath "$source/metadata.json" -Destination "$test/metadata.json" -Force
    'unlisted' | Set-Content -LiteralPath "$test/repo/unlisted.txt"
    Assert-Blocked 'Unexpected number'
    Remove-Item -LiteralPath "$test/repo/unlisted.txt"
    'changed' | Add-Content -LiteralPath "$test/repo/README.md"
    Assert-Blocked 'Listing does not match'
    Copy-Item -LiteralPath "$source/repo/README.md" -Destination "$test/repo/README.md" -Force
    'broken' | Add-Content -LiteralPath "$test/release/$($meta.apk)"
    Assert-Blocked 'Stale or modified'
    Write-Host 'Passed: wrong repository, wrong signer metadata, extra file, stale listing and changed APK.'
} finally {
    if (Test-Path -LiteralPath $test) {
        $full = (Resolve-Path -LiteralPath $test).Path
        if ((Split-Path -Parent $full) -eq $cache -and (Split-Path -Leaf $full) -match '^listing-test-[0-9a-f]{32}$') {
            Remove-Item -LiteralPath $full -Recurse -Force
        }
    }
}
