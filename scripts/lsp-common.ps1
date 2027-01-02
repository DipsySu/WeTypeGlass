# Public release identity. Changing the signer breaks in-place updates.
function Get-LspPlan {
    $root = Split-Path -Parent $PSScriptRoot
    $xml = [xml](Get-Content -LiteralPath "$root/app/src/main/AndroidManifest.xml" -Encoding utf8 -Raw)
    $ns = 'http://schemas.android.com/apk/res/android'
    $package = $xml.manifest.GetAttribute('package')
    $version = $xml.manifest.GetAttribute('versionName', $ns)
    $code = $xml.manifest.GetAttribute('versionCode', $ns)
    if ($package -cne 'io.github.dipsysu.wetypeglass' -or $code -notmatch '^[1-9][0-9]*$' -or
            $version -notmatch '^\d+\.\d+\.\d+([.-][A-Za-z0-9.-]+)?$') { throw 'Invalid release identity.' }
    [ordered]@{
        packageName = $package
        versionCode = [int] $code
        versionName = $version
        tag = "$code-$version"
        apk = "WeTypeGlass-$version.apk"
        certificateSha256 = 'dbe5826ceeef8531219acb28a5dba4355bfd4bdc3c573a2f8f2d220dc9ef216b'
        repository = "Xposed-Modules-Repo/$package"
    }
}

function Get-LspInputs($Plan) {
    $apk = $Plan.apk
    $tag = $Plan.tag
    # Explicit list only. No wildcards, private documentation or source archives.
    [ordered]@{
        'repo/README.md' = 'README.md'
        'repo/PRIVACY.md' = 'listing/PRIVACY.md'
        'repo/SUMMARY' = 'listing/SUMMARY'
        'repo/icon.png' = 'listing/icon.png'
        'repo/screenshots/settings.png' = 'docs/images/settings.png'
        'repo/screenshots/light-green.png' = 'docs/images/light-green.png'
        'repo/screenshots/dark-orange.png' = 'docs/images/dark-orange.png'
        'repo/screenshots/palette.jpg' = 'docs/images/palette.jpg'
        'release/notes.md' = "distribution/notes/$tag.md"
        "release/$apk" = "dist/release/$apk"
        "release/$apk.sha256" = "dist/release/$apk.sha256"
    }
}

function Get-PublicReadme([string] $Path) {
    # The source README is the listing. Only its image paths differ there.
    (Get-Content -LiteralPath $Path -Raw -Encoding utf8).Replace('src="docs/images/', 'src="./screenshots/').Replace('src="listing/icon.png"', 'src="./icon.png"')
}

function Assert-LspPermissions([string] $Tree, [string] $PackageName) {
    # Keep each element's attributes together. A name or protection level on a
    # neighbouring element must never satisfy the check for this permission.
    $nodes = $Tree -csplit '(?m)^[ \t]*E:[ \t]+'
    $declared = @($nodes -cmatch '^permission(?:\s|$)')
    $requested = @($nodes -cmatch '^uses-permission')
    $android = '(?m)^[ \t]*A: (?:http://schemas\.android\.com/apk/res/)?android:'
    $name = $android + 'name(?:\(0x01010003\))?="' + [regex]::Escape("$PackageName.permission.THEME_SYNC") + '"'
    # Android's PROTECTION_SIGNATURE is exactly 2. Do not accept additional flags.
    $signature = $android + 'protectionLevel(?:\(0x01010009\))?=(?:0x0*2|2|"signature"|signature)(?:[ \t]+\(Raw: [^\r\n]*\))?[ \t]*\r?$'
    if ($declared.Count -ne 1 -or $requested.Count -ne 1 -or
            $requested[0] -cnotmatch '^uses-permission(?:\s|$)' -or
            $requested[0] -cnotmatch $name -or $declared[0] -cnotmatch $name -or
            $declared[0] -cnotmatch $signature) {
        throw 'Expected only the module signature permission for theme sync.'
    }
}

# Staged paths are case-sensitive. Source-only documents must use repository links.
function Assert-LspReadmeLinks([string] $Markdown, [string[]] $Paths) {
    $links = @()
    $links += [regex]::Matches($Markdown, '\]\(([^)\s]+)(?:\s+"[^"]*")?\)') | ForEach-Object { $_.Groups[1].Value }
    $links += [regex]::Matches($Markdown, '(?:src|href)="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }
    foreach ($link in ($links | Select-Object -Unique)) {
        if ($link -match '^(?:#|[A-Za-z][A-Za-z0-9+.-]*:|//)') { continue }
        $relative = ($link -replace '^\./', '') -replace '[?#].*$', ''
        if ("repo/$relative" -cnotin $Paths) { throw "Broken local README link: $link" }
    }
}
