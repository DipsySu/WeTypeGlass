#requires -Version 7.0
# Validate the rendered listing independently of the release keystore and staged APK.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = Split-Path -Parent $PSScriptRoot
. "$root/scripts/lsp-common.ps1"
$paths = (Get-LspInputs (Get-LspPlan)).Keys
Assert-LspReadmeLinks (Get-PublicReadme "$root/README.md") $paths
Assert-LspReadmeLinks @'
[privacy](PRIVACY.md#local) [title](./PRIVACY.md "Privacy") [top](#top)
<img src="screenshots/palette.jpg"> <a href="./PRIVACY.md">Privacy</a>
[remote](https://example.org/FILE.md) [mail](mailto:user@example.org)
'@ $paths
foreach ($bad in @('[roadmap](ROADMAP.md)', '[test](./docs/OPTICS_VALIDATION.md#top)',
        '<img src="missing.png">', '[case](privacy.md)', '<a href="./missing.md">link</a>')) {
    try {
        Assert-LspReadmeLinks $bad $paths
    } catch {
        if ($_.Exception.Message -like 'Broken local README link*') { continue }
        throw
    }
    throw "Broken link was accepted: $bad"
}
Write-Host 'Passed: listing targets, bare and dot-relative paths, case, fragments and external links.'
