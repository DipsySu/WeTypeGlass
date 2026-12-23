# Only invoked during the opt-in 1Password release path. Configuration contains
# references and public metadata. Never deserialize a password or keystore here.
function Find-OnePasswordCli {
    $command = Get-Command op.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { return $command.Source }
    foreach ($path in @("$env:LOCALAPPDATA\Microsoft\WinGet\Links\op.exe", "$env:ProgramFiles\1Password CLI\op.exe")) {
        if (Test-Path -LiteralPath $path -PathType Leaf) { return $path }
    }
    $winget = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Packages\AgileBits.1Password.CLI_Microsoft.Winget.Source_8wekyb3d8bbwe\op.exe'
    if (Test-Path -LiteralPath $winget -PathType Leaf) { return $winget }
    throw '1Password CLI (op.exe) not found. See docs/SIGNING.md.'
}

function Read-SigningReferences([string] $Path) {
    if (!(Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw 'Missing signing.local.json. See docs/SIGNING.md.'
    }
    try { $config = Get-Content -LiteralPath $Path -Raw -Encoding utf8 | ConvertFrom-Json -AsHashtable }
    catch { throw 'Signing configuration must be a JSON object of references.' }
    $allowed = @('keystoreRef','passwordRef','keyPasswordRef','keyAlias','certificateSha256')
    if ($config -isnot [System.Collections.IDictionary] -or @($config.Keys | Where-Object { $_ -cnotin $allowed }).Count) {
        throw 'Unexpected signing config field. Only 1Password references, keyAlias and certificateSha256 are supported.'
    }
    foreach ($name in 'keystoreRef','passwordRef','keyPasswordRef') {
        if ($name -eq 'keyPasswordRef' -and !$config.Contains($name)) { continue }
        if ($config[$name] -isnot [string] -or $config[$name] -cnotmatch '^op://[^/\r\n]+/[^/\r\n]+/[^/\r\n]+(/[^/\r\n]+)?$') {
            throw "$name must contain an op:// reference."
        }
    }
    if ($config['keyAlias'] -isnot [string] -or $config['keyAlias'] -notmatch '^[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}$') {
        throw 'Invalid signing key alias.'
    }
    $pin = ([string]$config['certificateSha256']).Replace(':','').Trim()
    if ($pin -and $pin -notmatch '^[0-9a-fA-F]{64}$') { throw 'Invalid SHA-256 certificate fingerprint.' }
    $config['certificateSha256'] = $pin
    return $config
}

function Invoke-VaultSigning($Config, [string] $Op, [string] $Java, [string] $Jar, [string] $Work) {
    # Restrict the scratch directory before op writes the encrypted attachment.
    $dir = Join-Path ([System.IO.Path]::GetTempPath()) ('wetypeglass-sign-' + [guid]::NewGuid().ToString('N'))
    $store = Join-Path $dir 'release.p12'
    $null = New-Item -ItemType Directory -Path $dir -ErrorAction Stop
    try {
        $owner = [Security.Principal.WindowsIdentity]::GetCurrent().User
        $acl = [Security.AccessControl.DirectorySecurity]::new()
        $acl.SetAccessRuleProtection($true, $false)
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
            $owner, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
        Set-Acl -LiteralPath $dir -AclObject $acl -ErrorAction Stop
        # A CLI error can echo the complete private vault and item references.
        & $Op read --out-file $store $Config.keystoreRef 2>$null | Out-Null
        if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $store -PathType Leaf)) {
            throw '1Password did not supply the signing attachment. Check desktop authorization and the file reference.'
        }

        # Pass op:// references only to op. Resolved passwords live solely in
        # the signer subprocess, never in the build, test or compiler process.
        $psi = [Diagnostics.ProcessStartInfo]::new()
        $psi.FileName = $Op
        $psi.UseShellExecute = $false
        $psi.CreateNoWindow = $true
        $psi.RedirectStandardError = $true
        foreach ($name in @($psi.Environment.Keys)) {
            if ($psi.Environment[$name] -like 'op://*') { $null = $psi.Environment.Remove($name) }
        }
        $psi.Environment['WTG_STORE_PASSWORD'] = $Config.passwordRef
        $argsList = @('run','--',$Java,'-jar',$Jar,'sign','--ks',$store,'--ks-key-alias',$Config.keyAlias,
                      '--ks-pass','env:WTG_STORE_PASSWORD','--v4-signing-enabled','false')
        if ($Config['keyPasswordRef']) {
            $psi.Environment['WTG_KEY_PASSWORD'] = $Config.keyPasswordRef
            $argsList += @('--key-pass','env:WTG_KEY_PASSWORD')
        } else {
            $argsList += @('--key-pass','env:WTG_STORE_PASSWORD')
        }
        $argsList += @('--out', "$Work\signed.apk", "$Work\aligned.apk")
        foreach ($part in $argsList) { $psi.ArgumentList.Add($part) }
        $proc = [Diagnostics.Process]::Start($psi)
        try {
            $proc.StandardError.BaseStream.CopyTo([IO.Stream]::Null)
            $proc.WaitForExit()
            if ($proc.ExitCode -ne 0) { throw 'Signing failed. Check the 1Password item and signing alias.' }
        } finally { $proc.Dispose() }
    } finally {
        if (Test-Path -LiteralPath $store -PathType Leaf) { Remove-Item -LiteralPath $store -Force -ErrorAction Stop }
        [System.IO.Directory]::Delete($dir, $false)
    }
    $check = & $Java '-Duser.language=en' -jar $Jar verify --print-certs "$Work\signed.apk"
    if ($LASTEXITCODE -ne 0 -or ($check -join "`n") -notmatch 'Signer #1 certificate SHA-256 digest:\s*([a-fA-F0-9]{64})') {
        throw 'Could not verify the signing certificate.'
    }
    $fingerprint = $Matches[1]
    if ($Config.certificateSha256 -and $Config.certificateSha256 -ne $fingerprint) {
        throw 'Release certificate does not match the configured SHA-256 fingerprint.'
    }
    Write-Host "Signer certificate SHA-256: $fingerprint"
}
