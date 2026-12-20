# Copies a published UpDroid release into the local release folder.
#
#   pwsh scripts/archive-release.ps1 v1.0       # release.ps1 runs this
#
# Only published releases: builds of other commits are signed with a throwaway test key
# (only v* tags get the real one), so they are never archived.
# Reads versionName from app/build.gradle at the tag's commit, downloads the published
# APK, and writes:
#   <folder>\<version>\Android\UpDroid-<version>.apk and SHA256SUMS.txt
#   <folder>\<version>\Source\UpDroid-<version>-source.zip
# Running it again for the same release replaces the earlier copy.
#
# The folder is read from `.release-folder` in the repo root (git-ignored, one line with
# a full path). Without that file the script stops and copies nothing.

#Requires -Version 7.0
param([Parameter(Mandatory)][string]$Ref)

$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')

if (-not (Test-Path .release-folder)) { throw 'No .release-folder file; nothing to copy to.' }
$CopyFolder = (Get-Content .release-folder -TotalCount 1).Trim()

git fetch --quiet --tags origin
$sha = git rev-parse "$Ref^{commit}"
if ($LASTEXITCODE -ne 0) { throw "Unknown commit $Ref" }

$gradle = git show "${sha}:app/build.gradle" | Out-String
$m = [regex]::Match($gradle, "versionName\s+['""]([^'""]+)['""]")
if (-not $m.Success) { throw 'versionName not found in app/build.gradle' }
$version = $m.Groups[1].Value
$short = $sha.Substring(0, 7)
Write-Host "UpDroid $version from $short"

$tmp = Join-Path ([IO.Path]::GetTempPath()) "updroid-$short"
Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue

gh release view $Ref --json tagName 2>$null | Out-Null
if ($Ref -notlike 'v*' -or $LASTEXITCODE -ne 0) {
    throw "$Ref is not a published release: only releases are archived (other builds use a test key)"
}
# Archive exactly the APK people download.
gh release download $Ref -p "UpDroid-$version.apk" -D $tmp
if ($LASTEXITCODE -ne 0) { throw "Could not download UpDroid-$version.apk from release $Ref" }

$apk = Get-ChildItem $tmp -Filter *.apk | Select-Object -First 1
if (-not $apk) { throw "No APK downloaded for $Ref" }

$versionFolder = Join-Path $CopyFolder $version
$androidFolder = Join-Path $versionFolder 'Android'
$sourceFolder = Join-Path $versionFolder 'Source'
New-Item -ItemType Directory -Force $androidFolder, $sourceFolder | Out-Null

$name = "UpDroid-$version.apk"
Copy-Item $apk.FullName (Join-Path $androidFolder $name) -Force
$hash = (Get-FileHash (Join-Path $androidFolder $name) -Algorithm SHA256).Hash.ToLower()
Set-Content (Join-Path $androidFolder 'SHA256SUMS.txt') "$hash  $name" -NoNewline

git archive --format zip --prefix "UpDroid-$version/" -o (Join-Path $sourceFolder "UpDroid-$version-source.zip") $sha
if ($LASTEXITCODE -ne 0) { throw 'Could not create the source zip' }

Remove-Item -Recurse -Force $tmp
Write-Host "Saved UpDroid $version ($short) to $versionFolder"
