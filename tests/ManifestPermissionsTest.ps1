#requires -Version 7.0
# Offline checks for the release APK's aapt2 dump xmltree output (pure API 102: zero permissions).
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. "$PSScriptRoot/../scripts/lsp-common.ps1"
$package = (Get-LspPlan).packageName
$android = 'http://schemas.android.com/apk/res/android'

$clean = @"
      E: application (line=9)
        A: ${android}:name(0x01010003)="io.github.wetypeglass.GlassApp" (Raw: "io.github.wetypeglass.GlassApp")
"@
Assert-LspPermissions $clean $package

function Assert-Rejected([string] $Sample, [string] $Reason) {
    try { Assert-LspPermissions $Sample $package }
    catch {
        if ($_.Exception.Message -cne 'Expected zero declared or requested permissions in the API 102 module manifest.') { throw }
        return
    }
    throw "Unexpected permission check success: $Reason"
}

$decl = @"
      E: permission (line=7)
        A: ${android}:name(0x01010003)="$package.permission.THEME_SYNC" (Raw: "$package.permission.THEME_SYNC")
"@
$req = @"
      E: uses-permission (line=10)
        A: ${android}:name(0x01010003)="android.permission.INTERNET" (Raw: "android.permission.INTERNET")
"@
$req23 = $req.Replace('uses-permission', 'uses-permission-sdk-23')
Assert-Rejected $decl 'declared permission'
Assert-Rejected $req 'requested permission'
Assert-Rejected $req23 'conditional permission'
Assert-Rejected "$decl`n$req" 'both declared and requested'
Write-Host 'Passed: API 102 module manifest declares and requests zero permissions.'
