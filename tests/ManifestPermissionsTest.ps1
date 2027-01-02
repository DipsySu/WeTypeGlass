#requires -Version 7.0
# Offline checks for the release APK's aapt2 dump xmltree output.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. "$PSScriptRoot/../scripts/lsp-common.ps1"
$package = (Get-LspPlan).packageName
$sync = "$package.permission.THEME_SYNC"
$android = 'http://schemas.android.com/apk/res/android'
$declaration = @"
      E: permission (line=7)
        A: ${android}:name(0x01010003)="$sync" (Raw: "$sync")
        A: ${android}:protectionLevel(0x01010009)=0x00000002
"@
$request = @"
      E: uses-permission (line=10)
        A: ${android}:name(0x01010003)="$sync" (Raw: "$sync")
"@
$tree = "$declaration`n$request"
function Assert-Rejected([string] $Sample, [string] $Reason) {
    try { Assert-LspPermissions $Sample $package }
    catch {
        if ($_.Exception.Message -cne 'Expected only the module signature permission for theme sync.') { throw }
        return
    }
    throw "Unexpected permission check success: $Reason"
}

foreach ($level in '0x00000002', '0x2', '2', 'signature') {
    Assert-LspPermissions ($tree.Replace('0x00000002', $level)) $package
}
Assert-Rejected $declaration 'missing request'
Assert-Rejected $request 'missing declaration'
Assert-Rejected "$tree`n$declaration" 'duplicate declaration'
Assert-Rejected "$tree`n$request" 'duplicate request'
Assert-Rejected ($tree.Replace('0x00000002', '0x00000001')) 'dangerous permission'
Assert-Rejected ($tree.Replace('0x00000002', '0x12')) 'additional flags'
Assert-Rejected ($tree.Replace('uses-permission', 'uses-permission-sdk-23')) 'conditional request'
Assert-Rejected ($tree.Replace($sync, "$sync.EXTRA")) 'different permission name'
Assert-Rejected ($tree.Replace($package, 'io.github.wetypeglass')) 'development package'
$other = $request.Replace($sync, 'android.permission.INTERNET')
Assert-Rejected "$tree`n$other" 'additional permission'
Assert-Rejected "$declaration`n$other" 'wrong request'
Assert-Rejected ($declaration.Replace($sync, 'android.permission.INTERNET') + "`n$request") 'wrong declaration'
Write-Host 'Passed: only the release theme sync signature permission is declared and requested.'
