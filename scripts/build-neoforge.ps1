# build-neoforge.ps1 -- build ChunkSmith NeoForge jars into dist/.
# Covers BOTH the pre-26 per-version cells (NeoForge/<v>, cog-gen + gradlew) AND the unified 26 line
# (NeoForge/26, -P matrix + PACK_FORMAT range-form). MC 26.3 has no NeoForge yet. Lives in scripts/.
#
# Usage:
#   pwsh scripts/build-neoforge.ps1               # build EVERYTHING (all pre-26 cells + 26.1/26.2)
#   pwsh scripts/build-neoforge.ps1 1.21.8        # build one pre-26 cell
#   pwsh scripts/build-neoforge.ps1 26.2          # build one 26.X target
param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Only)
$ErrorActionPreference = "Stop"
$repo   = Split-Path $PSScriptRoot -Parent
$loader = "NeoForge"
$root   = Join-Path $repo $loader
$dist   = Join-Path $repo "dist"
$cogGen = Join-Path $PSScriptRoot "cog-gen.ps1"
New-Item -ItemType Directory -Force -Path $dist | Out-Null

# --- single-build guard -------------------------------------------------------------------
# All loader cells share the ONE shared_common subproject, and every cell build runs
# :chunksmith-common:clean. Two builds at once race on shared_common/build -- one wipes the
# classes the other is compiling against, which shows up as a bogus
# "package com.kishku7.chunksmith.util does not exist" in the cell's own sources. Never run two.
$lockFile = Join-Path $repo ".build-lock"
if (Test-Path $lockFile) {
  $owner = (Get-Content $lockFile -Raw -ErrorAction SilentlyContinue).Trim()
  throw "Another ChunkSmith build appears to be running ($owner). Cell builds share shared_common and MUST NOT overlap. If this is stale, delete: $lockFile"
}
Set-Content -Path $lockFile -Value "pid=$PID started=$(Get-Date -Format o)" -Encoding ascii
try {
# --- dist hygiene (2026-09-18) ------------------------------------------------------------
# dist/ must only ever hold the CURRENT version. It had reached 226 jars across ten versions, and
# that is not merely clutter: deploy_profiles.py matches a jar per cell, two candidates make the
# match AMBIGUOUS, and it then falls back to a filename-version tiebreak -- so a string comparison
# decides which binary a release is gated on. Pruning is VERSION-SCOPED, never "empty dist/",
# because build-stage.ps1 runs the loader builders back to back and a blanket wipe here would
# delete the jars the previous builder just produced in the same run. See dist-prune.ps1.
& (Join-Path $PSScriptRoot "dist-prune.ps1")


# 26-line matrix (unified NeoForge/26 cell; -P + PACK_FORMAT). pack_format is read from each MC build's own resources/version.json -- never extrapolated.
$m26 = [ordered]@{
  "26.1" = @{ mc = "26.1.2"; nf = "26.1.2.114";      nfRange = "[26.1.0.0-beta,)"; mcRange = "[26.1,26.2)"; packFormat = "84" }
  "26.2" = @{ mc = "26.2";   nf = "26.2.0.88";       nfRange = "[26.2.0-alpha,)"; mcRange = "[26.2,26.3)"; packFormat = "88" }
  "26.3" = @{ mc = "26.3";   nf = "26.3.0.58-beta";  nfRange = "[26.3.0-alpha,)"; mcRange = "[26.3,26.4)"; packFormat = "97" }
  "26.4" = @{ mc = "26.4";   nf = "26.4.0.19-beta";   nfRange = "[26.4.0-alpha,)"; mcRange = "[26.4,26.5)"; packFormat = "104" }
}
$preCells = Get-ChildItem $root -Directory | Where-Object { $_.Name -ne "26" } | Select-Object -ExpandProperty Name | Sort-Object

if ($Only) {
  $targets = $Only
  foreach ($t in $targets) {
    if (-not $m26.Contains($t) -and $preCells -notcontains $t) {
      throw "Unknown NeoForge target '$t' (pre-26 cells: $($preCells -join ', ') ; 26 line: $($m26.Keys -join ', '))"
    }
  }
} else {
  $targets = @($preCells) + @($m26.Keys)
}

function Build-PreCell($v) {
  $cellPath = Join-Path $root $v
  $modver = (Select-String -Path (Join-Path $cellPath "gradle.properties") -Pattern '^version=(.+)$').Matches[0].Groups[1].Value
  Write-Host "=== $loader/$v  (pre-26 cell, modver=$modver) ==="
  & $cogGen -Cell "$loader/$v" -McVer $v -Loader $loader
  if ($LASTEXITCODE -ne 0) { throw "cog-gen FAILED for $loader/$v" }
  Push-Location $cellPath
  & ".\gradlew.bat" clean build --no-daemon
  $rc = $LASTEXITCODE; Pop-Location
  if ($rc -ne 0) { throw "Build FAILED for $loader/$v" }
  $jar = Get-ChildItem (Join-Path $cellPath "build\libs") -Filter "Chunksmith-$loader-*.jar" |
         Where-Object { $_.Name -notmatch 'noshade|slim|sources|dev-shadow' } | Sort-Object LastWriteTime | Select-Object -Last 1
  if (-not $jar) { throw "No built jar for $loader/$v" }
  $dest = Join-Path $dist ("chunksmith-{0}+{1}-neoforge.jar" -f $modver, $v)
  Copy-Item $jar.FullName $dest -Force
  Write-Host "  -> $dest"
}

function Build-26($v) {
  $cell = Join-Path $root "26"
  $mm = $m26[$v]
  $modver = (Select-String -Path (Join-Path $cell "gradle.properties") -Pattern '^version=(.+)$').Matches[0].Groups[1].Value
  Write-Host "=== $loader/26 -> $v  (neoforge=$($mm.nf)  pack_format=$($mm.packFormat)) ==="
  # Pass the REAL target version, not the literal "26". Cog gates are evaluated against
      # whatever lands here, so hardcoding "26" made every 26.x cell cog as if it were 26.0 --
      # which silently gave 26.2 and 26.3 the 26.1 form of any gate that keys on the 26 MINOR.
      # Harmless until one did: compat.screen_holder (the world-enter screen accessor moved onto
      # Minecraft.gui at 26.2) resolved to the 26.1 form on every cell and broke the 26.2 build.
      # Verified before changing: screen_holder is the ONLY gate whose answer differs across the
      # 26 family, so this is a no-op for every existing gate.
      & $cogGen -Cell "$loader/26" -McVer $mm.mc -Loader $loader
  if ($LASTEXITCODE -ne 0) { throw "cog-gen FAILED for $loader/26 -> $v" }
  $env:NEOFORGE_RANGE = $mm.nfRange
  $env:MC_RANGE = $mm.mcRange
  $env:PACK_FORMAT = $mm.packFormat
  Push-Location $cell
  & ".\gradlew.bat" clean build "-PneoforgeVersion=$($mm.nf)" --no-daemon
  $rc = $LASTEXITCODE; Pop-Location
  if ($rc -ne 0) { throw "Build FAILED for $v" }
  $jar = Get-ChildItem (Join-Path $cell "build\libs") -Filter "Chunksmith-NeoForge-*.jar" |
         Where-Object { $_.Name -notmatch 'slim|sources' } | Sort-Object LastWriteTime | Select-Object -Last 1
  $dest = Join-Path $dist ("chunksmith-{0}+{1}-neoforge.jar" -f $modver, $v)
  Copy-Item $jar.FullName $dest -Force
  Write-Host "  -> $dest"
}

# Build every requested cell even if one fails: a single failing cell must NOT hide the state of
# the rest of the matrix (it used to throw, so later cells were never built and a 'full build'
# was silently partial). Failures are collected, reported, and the script exits non-zero.
$failed = @()
foreach ($t in $targets) {
  try {
    if ($m26.Contains($t)) { Build-26 $t } else { Build-PreCell $t }
  } catch {
    Write-Host "!!! CELL FAILED: NeoForge/$t -- $($_.Exception.Message)" -ForegroundColor Red
    $failed += $t
  }
}
if ($failed.Count -gt 0) {
  Write-Host ""
  Write-Host "NeoForge build FINISHED WITH FAILURES ($($failed.Count)): $($failed -join ', ')" -ForegroundColor Red
  Write-Host "Jars for the cells that DID build are in $dist"
  exit 1
}
Write-Host "NeoForge build complete. Jars in $dist"
} finally {
  Remove-Item $lockFile -Force -ErrorAction SilentlyContinue
}
