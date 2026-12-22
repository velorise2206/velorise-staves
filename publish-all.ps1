[CmdletBinding()]
param(
    [switch]$DryRun,
    [ValidateSet('release', 'beta', 'alpha')]
    [string]$ReleaseType = '',
    [ValidateSet('all', 'curseforge', 'modrinth')]
    [string]$Platform = 'curseforge',
    [string]$CurseForgeProjectId = '1798871',
    [string]$ModrinthSlug = 'velorises-staves-elements',
    [string]$ChangelogPath = '',
    [string]$ChangelogText = '',
    [string[]]$Targets = @()
)

$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
$WorkspaceParent = Split-Path -Parent $Root.TrimEnd('\', '/')
$ModsDir = Join-Path (Join-Path $WorkspaceParent 'mods') 'velorise_staves'

function Read-GradleProp {
    param([string]$FilePath, [string]$Key)
    if (-not (Test-Path $FilePath)) { return $null }
    $line = Get-Content $FilePath | Where-Object { $_ -match "^\s*$([regex]::Escape($Key))\s*=\s*(.*)$" } | Select-Object -First 1
    if ($line -and $line -match "^\s*$([regex]::Escape($Key))\s*=\s*(.*)$") {
        return $matches[1].Trim()
    }
    return $null
}

# All supported Velorise's Staves & Elements loader targets
$AllPorts = @(
    @{ Target = '1.20.1-forge';    Props = '1.20.1\forge\gradle.properties';    JarPrefix = 'velorise_staves-1.20.1-forge';    GameVersions = @('1.20.1'); Java = 'Java 17'; CfLoaders = @('Forge');    MrLoaders = @('forge') },
    @{ Target = '1.21.1-neoforge'; Props = '1.21.1\neoforge\gradle.properties'; JarPrefix = 'velorise_staves-1.21.1-neoforge'; GameVersions = @('1.21.1'); Java = 'Java 21'; CfLoaders = @('NeoForge'); MrLoaders = @('neoforge') },
    @{ Target = '1.21.1-fabric';   Props = '1.21.1\fabric\gradle.properties';   JarPrefix = 'velorise_staves-1.21.1-fabric';   GameVersions = @('1.21.1'); Java = 'Java 21'; CfLoaders = @('Fabric');   MrLoaders = @('fabric') }
)

if ($Targets -and $Targets.Count -gt 0) {
    $selected = @($AllPorts | Where-Object { $Targets -contains $_.Target })
    if ($selected.Count -ne $Targets.Count) {
        $known = $AllPorts | ForEach-Object { $_.Target }
        $unknown = $Targets | Where-Object { $known -notcontains $_ }
        throw "Unknown target(s): $($unknown -join ', '). Valid targets: $($known -join ', ')"
    }
} else {
    $selected = $AllPorts
}

# Verify every expected JAR exists before uploading anything
$plan = @()
$missing = @()
foreach ($p in $selected) {
    $ver = Read-GradleProp -FilePath (Join-Path $Root $p.Props) -Key 'mod_version'
    if (-not $ver) { throw "Could not read mod_version from $($p.Props)" }
    $jarName = "$($p.JarPrefix)-$ver.jar"
    $jarPath = Join-Path $ModsDir $jarName
    if (-not (Test-Path $jarPath)) {
        $missing += $jarName
    } else {
        $rel = $ReleaseType
        if (-not $rel) {
            if ($ver -match 'alpha') { $rel = 'alpha' }
            elseif ($ver -match 'beta|rc') { $rel = 'beta' }
            else { $rel = 'release' }
        }
        $plan += [PSCustomObject]@{
            Port        = $p
            Version     = $ver
            ReleaseType = $rel
            JarName     = $jarName
            JarPath     = $jarPath
            SizeMB      = [math]::Round((Get-Item $jarPath).Length / 1MB, 2)
        }
    }
}

if ($missing.Count -gt 0) {
    throw "Missing $($missing.Count) JAR(s) in ${ModsDir}:`n  - $($missing -join "`n  - ")"
}

# Extract changelog
$PrimaryVersion = $plan[0].Version
if ($ChangelogText) {
    $Changelog = $ChangelogText.Trim()
} elseif ($ChangelogPath) {
    if (-not (Test-Path $ChangelogPath)) { throw "Changelog file not found: $ChangelogPath" }
    $Changelog = (Get-Content $ChangelogPath -Raw -Encoding UTF8).Trim()
} else {
    $clFile = Join-Path $Root 'CHANGELOG.md'
    $rawCl = Get-Content $clFile -Raw -Encoding UTF8
    if ($rawCl -match "(?s)(## \[$([regex]::Escape($PrimaryVersion))\].*?)(?=\r?\n---\r?\n|\r?\n## \[|\z)") {
        $Changelog = $matches[1].Trim()
    } else {
        $Changelog = "Release v$PrimaryVersion"
    }
}

$doCF = ($Platform -eq 'all' -or $Platform -eq 'curseforge')
$doMR = ($Platform -eq 'all' -or $Platform -eq 'modrinth')

Write-Host "=== Velorise's Staves & Elements Publisher ===" -ForegroundColor Cyan
Write-Host "Platform(s)    : $Platform (CF=$doCF, MR=$doMR)" -ForegroundColor Cyan
Write-Host "CF Project ID  : $CurseForgeProjectId" -ForegroundColor Cyan
Write-Host "MR Slug        : $ModrinthSlug" -ForegroundColor Cyan
Write-Host "Targets        : $($plan.Count) / $($AllPorts.Count)" -ForegroundColor Cyan
Write-Host "Changelog size : $($Changelog.Length) chars" -ForegroundColor Cyan
Write-Host "DryRun         : $DryRun" -ForegroundColor Cyan
Write-Host ""

$plan | ForEach-Object {
    [PSCustomObject]@{
        Target       = $_.Port.Target
        Version      = $_.Version
        Type         = $_.ReleaseType
        Jar          = $_.JarName
        SizeMB       = $_.SizeMB
        Loaders      = ($_.Port.CfLoaders -join ',')
        GameVersions = ($_.Port.GameVersions -join ',')
        Java         = $_.Port.Java
    }
} | Format-Table -AutoSize

if ($DryRun) {
    Write-Host "[DRY RUN] All $($plan.Count) JAR(s) verified. No files uploaded." -ForegroundColor Yellow
    exit 0
}

$allResults = @()

# --- CURSEFORGE UPLOAD ---
if ($doCF) {
    $cfToken = $env:CURSEFORGE_TOKEN
    if (-not $cfToken) { $cfToken = [Environment]::GetEnvironmentVariable('CURSEFORGE_TOKEN', 'User') }
    if (-not $cfToken) { throw 'Missing CURSEFORGE_TOKEN environment variable.' }

    Write-Host "Fetching CurseForge game version IDs..." -ForegroundColor DarkCyan
    $versionsJson = & curl.exe -sSL -H "X-Api-Token: $cfToken" "https://minecraft.curseforge.com/api/game/versions"
    if ($LASTEXITCODE -ne 0 -or -not $versionsJson) { throw 'Failed to fetch CurseForge game versions API.' }
    $cfVersions = $versionsJson | ConvertFrom-Json
    if ($cfVersions -isnot [System.Array]) { throw "Unexpected CurseForge versions API response: $versionsJson" }

    $versionMap = @{}
    foreach ($v in $cfVersions) {
        if (-not $versionMap.ContainsKey($v.name)) {
            $versionMap[$v.name] = [System.Collections.Generic.List[object]]::new()
        }
        $versionMap[$v.name].Add($v)
    }

    function Resolve-CfVersionId {
        param([string]$Name)
        if (-not $versionMap.ContainsKey($Name)) {
            throw "CurseForge game version tag not found: '$Name'"
        }
        return [int]$versionMap[$Name][0].id
    }

    $cfRelations = @{
        projects = @(
            @{ slug = 'velorise-teyvat-bosses'; type = 'optionalDependency' }
        )
    }

    foreach ($item in $plan) {
        $p = $item.Port
        $ids = [System.Collections.Generic.List[int]]::new()
        foreach ($gv in $p.GameVersions) { $ids.Add((Resolve-CfVersionId -Name $gv)) }
        foreach ($ldr in $p.CfLoaders)   { $ids.Add((Resolve-CfVersionId -Name $ldr)) }
        $ids.Add((Resolve-CfVersionId -Name 'Client'))
        $ids.Add((Resolve-CfVersionId -Name 'Server'))
        $ids.Add((Resolve-CfVersionId -Name $p.Java))

        $meta = @{
            changelog     = $Changelog
            changelogType = 'markdown'
            displayName   = "Velorise's Staves & Elements $($item.Version) ($($p.Target))"
            gameVersions  = ($ids | Select-Object -Unique)
            releaseType   = $item.ReleaseType
            relations     = $cfRelations
        } | ConvertTo-Json -Depth 6 -Compress

        $metaFile = [System.IO.Path]::GetTempFileName()
        try {
            [System.IO.File]::WriteAllText($metaFile, $meta, [System.Text.UTF8Encoding]::new($false))
            Write-Host "[CF] Uploading $($item.JarName) ($($item.SizeMB) MB)..." -NoNewline
            $resp = & curl.exe -sSL -w "`n%{http_code}" `
                -H "X-Api-Token: $cfToken" `
                -F "metadata=<$metaFile;type=application/json" `
                -F "file=@$($item.JarPath)" `
                "https://minecraft.curseforge.com/api/projects/$CurseForgeProjectId/upload-file"
            $lines = $resp -split "`r?`n"
            $httpCode = $lines[-1]
            $body = ($lines[0..($lines.Count - 2)] -join "`n").Trim()

            if ($httpCode -eq '200') {
                $parsed = $body | ConvertFrom-Json
                Write-Host " OK (fileId=$($parsed.id))" -ForegroundColor Green
                $allResults += [PSCustomObject]@{ Platform = 'CurseForge'; Jar = $item.JarName; Status = 'OK'; Id = $parsed.id }
            } else {
                Write-Host " FAILED (HTTP $httpCode): $body" -ForegroundColor Red
                $allResults += [PSCustomObject]@{ Platform = 'CurseForge'; Jar = $item.JarName; Status = "FAIL ($httpCode)"; Id = '' }
            }
        } finally {
            Remove-Item $metaFile -Force -ErrorAction SilentlyContinue
        }
    }
}

# --- MODRINTH UPLOAD ---
if ($doMR) {
    $mrToken = $env:MODRINTH_TOKEN
    if (-not $mrToken) { $mrToken = [Environment]::GetEnvironmentVariable('MODRINTH_TOKEN', 'User') }
    if (-not $mrToken) { throw 'Missing MODRINTH_TOKEN environment variable.' }

    $projJson = & curl.exe -sSL -H "Authorization: $mrToken" "https://api.modrinth.com/v2/project/$ModrinthSlug"
    if ($LASTEXITCODE -ne 0 -or -not $projJson) { throw "Failed to fetch Modrinth project '$ModrinthSlug'." }
    $proj = $projJson | ConvertFrom-Json
    if (-not $proj.id) { throw "Modrinth project '$ModrinthSlug' not found or not accessible: $projJson" }

    foreach ($item in $plan) {
        $p = $item.Port
        $data = @{
            name            = "Velorise's Staves & Elements $($item.Version) ($($p.Target))"
            version_number  = "$($item.Version)+$($p.Target)"
            changelog       = $Changelog
            dependencies    = @()
            game_versions   = $p.GameVersions
            version_type    = $item.ReleaseType
            loaders         = $p.MrLoaders
            featured        = $true
            project_id      = $proj.id
            file_parts      = @('file')
            primary_file    = 'file'
        } | ConvertTo-Json -Depth 6 -Compress

        $dataFile = [System.IO.Path]::GetTempFileName()
        try {
            [System.IO.File]::WriteAllText($dataFile, $data, [System.Text.UTF8Encoding]::new($false))
            Write-Host "[MR] Uploading $($item.JarName) ($($item.SizeMB) MB)..." -NoNewline
            $resp = & curl.exe -sSL -w "`n%{http_code}" `
                -H "Authorization: $mrToken" `
                -F "data=<$dataFile;type=application/json" `
                -F "file=@$($item.JarPath)" `
                "https://api.modrinth.com/v2/version"
            $lines = $resp -split "`r?`n"
            $httpCode = $lines[-1]
            $body = ($lines[0..($lines.Count - 2)] -join "`n").Trim()

            if ($httpCode -eq '200') {
                $parsed = $body | ConvertFrom-Json
                Write-Host " OK (versionId=$($parsed.id))" -ForegroundColor Green
                $allResults += [PSCustomObject]@{ Platform = 'Modrinth'; Jar = $item.JarName; Status = 'OK'; Id = $parsed.id }
            } else {
                Write-Host " FAILED (HTTP $httpCode): $body" -ForegroundColor Red
                $allResults += [PSCustomObject]@{ Platform = 'Modrinth'; Jar = $item.JarName; Status = "FAIL ($httpCode)"; Id = '' }
            }
        } finally {
            Remove-Item $dataFile -Force -ErrorAction SilentlyContinue
        }
    }
}

Write-Host "`n=== Upload Summary ===" -ForegroundColor Cyan
$allResults | Format-Table -AutoSize
$failed = @($allResults | Where-Object { $_.Status -ne 'OK' })
if ($failed.Count -gt 0) {
    throw "$($failed.Count) upload(s) failed!"
}
Write-Host "All $($allResults.Count) upload(s) completed successfully!" -ForegroundColor Green
