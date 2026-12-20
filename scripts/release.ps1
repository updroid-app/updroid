# Releases the version on origin/main.
#
#   pwsh scripts/release.ps1
#
# Before running: CHANGELOG.md has a "## x.y (yyyy-mm-dd)" section, app/build.gradle has
# versionName 'x.y', and that commit ("UpDroid x.y") is pushed to main.
#
# The script checks both and that the commit's build on main passed, pushes the tag vx.y (its build publishes the GitHub release vx.y
# and refreshes "latest"), waits for that release, then archives it with archive-release.ps1.

#Requires -Version 7.0
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')

git fetch --quiet --tags origin
$sha = git rev-parse 'origin/main^{commit}'

$gradle = git show "${sha}:app/build.gradle" | Out-String
$m = [regex]::Match($gradle, "versionName\s+['""]([^'""]+)['""]")
if (-not $m.Success) { throw 'versionName not found in app/build.gradle' }
$version = $m.Groups[1].Value
$tag = "v$version"

$changelog = git show "${sha}:CHANGELOG.md" | Out-String
if ($changelog -notmatch "(?m)^## $([regex]::Escape($version))( |$)") {
    throw "CHANGELOG.md on main has no '## $version' section"
}
if ($changelog -notmatch "(?m)^## $([regex]::Escape($version)) \(\d{4}-\d{2}-\d{2}\)\s*$") {
    throw "CHANGELOG.md on main: the '## $version' heading needs the release date, as '## $version (yyyy-mm-dd)'"
}
if (git tag --list $tag) { throw "Tag $tag already exists" }

# A tag is public: only tag a commit whose build on main passed (both jobs).
$run = gh run list --workflow build.yml --commit $sha --event push --branch main --limit 1 `
    --json databaseId,status,conclusion | ConvertFrom-Json | Select-Object -First 1
if (-not $run) { throw "No Build APK run on main for $($sha.Substring(0, 7)) yet" }
if ($run.status -ne 'completed') { throw "The Build APK run on main ($($run.databaseId)) hasn't finished; try again when it has" }
if ($run.conclusion -ne 'success') { throw "The Build APK run on main ($($run.databaseId)) is '$($run.conclusion)': fix it before releasing" }

Write-Host "Releasing UpDroid $version from $($sha.Substring(0, 7))"
git tag $tag $sha
git push origin "refs/tags/${tag}"
if ($LASTEXITCODE -ne 0) { throw "Could not push $tag" }

# Wait for the tag's build to publish the release: it waits for the emulator run (about 15 minutes).
for ($i = 0; $i -lt 210; $i++) {
    gh release view $tag --json tagName 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { break }
    Start-Sleep -Seconds 10
}
gh release view $tag --json url --jq .url
if ($LASTEXITCODE -ne 0) { throw "Release $tag didn't appear; check the Build APK run for the tag" }

& (Join-Path $PSScriptRoot 'archive-release.ps1') $tag
