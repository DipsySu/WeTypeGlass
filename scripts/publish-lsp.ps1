#requires -Version 7.0
# Offline by default. -Publish -Draft still pushes the public listing.
[CmdletBinding()]
param(
    [string] $Stage = (Join-Path $PSScriptRoot '..\dist\lsposed'),
    [switch] $Publish,
    [switch] $Draft
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$stage = (Resolve-Path -LiteralPath $Stage).Path
& "$PSScriptRoot\verify-lsp.ps1" -Stage $stage
$meta = Get-Content -LiteralPath "$stage/metadata.json" -Raw | ConvertFrom-Json
$repo = 'Xposed-Modules-Repo/io.github.dipsysu.wetypeglass'
$tag = "$($meta.versionCode)-$($meta.versionName)"
if ($meta.repository -cne $repo -or $meta.tag -cne $tag -or
        $tag -cnotmatch '^[1-9][0-9]*-[0-9]+\.[0-9]+\.[0-9]+([.-][A-Za-z0-9.-]+)?$' -or
        $meta.apk -cne "WeTypeGlass-$($meta.versionName).apk") { throw 'Unexpected release target.' }
$listing = @('README.md', 'PRIVACY.md', 'SUMMARY', 'icon.png',
    'screenshots/settings.png', 'screenshots/light-green.png', 'screenshots/dark-orange.png',
    'screenshots/palette.jpg')
$apk = "$stage/release/$($meta.apk)"
$notes = "$stage/release/notes.md"
Write-Host "Repository  $repo"
Write-Host "Listing     $($listing -join ', ')"
Write-Host "Release     $tag  $($meta.apk)  $($meta.apk).sha256"
Write-Host "Notes       $notes"
if (!$Publish) {
    Write-Host 'Offline preview. Use -Publish to push the public listing and create the release.'
    return
}
if (!(Get-Command gh -CommandType Application -ErrorAction SilentlyContinue)) {
    throw 'Publication requires GitHub CLI and an authorized maintainer account. See docs/PUBLISHING.md.'
}

function Invoke-PublicTool([string] $Program, [string[]] $Argv) {
    & $Program @Argv
    if ($LASTEXITCODE -ne 0) { throw "$Program $($Argv[0]) failed. Check the public repository before retrying." }
}

if ($env:GIT_DIR -or $env:GIT_WORK_TREE -or $env:GIT_INDEX_FILE) { throw 'Remove Git directory overrides first.' }
$url = "https://github.com/$repo.git"
$remote = Invoke-PublicTool gh @('api', '--hostname', 'github.com', "repos/$repo") | ConvertFrom-Json
if ($remote.full_name -cne $repo -or $remote.private -or !$remote.permissions.push -or
        [string]::IsNullOrWhiteSpace($remote.description)) {
    throw 'Accept the module invitation and set the public repository description in GitHub first.'
}
$branch = $remote.default_branch
$releases = Invoke-PublicTool gh @('api', '--hostname', 'github.com', '--paginate',
    "repos/$repo/releases?per_page=100", '--jq', '.[].tag_name')
$refs = Invoke-PublicTool git @('ls-remote', '--refs', $url, "refs/tags/$tag", "refs/heads/$tag")
if ($refs -or $releases -contains $tag) { throw "Already exists as a branch, tag or release: $tag" }

$temp = (Resolve-Path -LiteralPath ([IO.Path]::GetTempPath())).Path.TrimEnd('\','/')
$work = Join-Path $temp ('wetypeglass-listing-' + [guid]::NewGuid().ToString('N'))
function Invoke-ListingGit { Invoke-PublicTool git (@('-C', $work) + $args) }
try {
    Invoke-PublicTool git @('clone', '--no-checkout', '--no-tags', '--single-branch', $url, $work)
    if ((Invoke-ListingGit remote get-url --push origin) -cne $url) { throw 'Unexpected push URL.' }
    # Start from the remote tree, including files owned by other maintainers.
    # Stage only these blobs. Never check out or follow links from the remote.
    if (Invoke-ListingGit branch --list) { Invoke-ListingGit read-tree HEAD }
    foreach ($path in $listing) {
        $blob = Invoke-ListingGit hash-object -w --no-filters -- "$stage/repo/$path"
        Invoke-ListingGit update-index --add --cacheinfo "100644,$blob,$path"
    }
    $changes = @(Invoke-ListingGit diff --cached --no-renames --name-only)
    if ($changes | Where-Object { $_ -cnotin $listing }) { throw 'Unexpected listing changes.' }
    if ($changes.Count) {
        $user = Invoke-PublicTool gh @('api', '--hostname', 'github.com', 'user') | ConvertFrom-Json
        $email = "$($user.id)+$($user.login)@users.noreply.github.com"
        Invoke-ListingGit -c "user.name=$($user.login)" -c "user.email=$email" commit -m "WeTypeGlass $tag"
        Invoke-ListingGit push origin "HEAD:refs/heads/$branch"
    }
    $head = Invoke-ListingGit rev-parse --verify HEAD
    $release = @('release', 'create', $tag, '--repo', "github.com/$repo", '--target', $head,
        '--title', $meta.versionName, '--notes-file', $notes, $apk, "$apk.sha256")
    if ($Draft) { $release += '--draft' }
    Invoke-PublicTool gh $release
} finally {
    if (Test-Path -LiteralPath $work) {
        $full = (Resolve-Path -LiteralPath $work).Path
        if ((Split-Path -Parent $full) -eq $temp -and (Split-Path -Leaf $full) -match '^wetypeglass-listing-[0-9a-f]{32}$') {
            Remove-Item -LiteralPath $full -Recurse -Force
        }
    }
}
