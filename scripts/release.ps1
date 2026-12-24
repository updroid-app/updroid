# Releases the version on origin/main.
#
#   pwsh scripts/release.ps1
#
# Before running: CHANGELOG.md has a "## x.y (yyyy-mm-dd)" section, app/build.gradle has
# versionName 'x.y', and that commit ("UpDroid x.y") is pushed to main.
#
# The script checks both and that the commit's build on main passed, pushes the tag vx.y, and waits
# for the tag's build. That build stops before it publishes: try its signed APK on a phone, ask the owner,
# then approve or reject it with the command this prints. Once approved it publishes
# the GitHub release vx.y and refreshes "latest", and the script archives the release with archive-release.ps1.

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

# Without a required reviewer the tag's build would fail before publishing.
$rules = gh api 'repos/{owner}/{repo}/environments/release' --jq '.protection_rules[].type' 2>$null
if ($LASTEXITCODE -ne 0 -or $rules -notcontains 'required_reviewers') {
    throw "The repository has no 'release' environment with a required reviewer (see CLAUDE.md, Releases)"
}

Write-Host "Releasing UpDroid $version from $($sha.Substring(0, 7))"
git tag $tag $sha
git push origin "refs/tags/${tag}"
if ($LASTEXITCODE -ne 0) { throw "Could not push $tag" }

# Wait for the tag's build: about 15 minutes of tests, then the approval, which can take as long as it needs.
$told = $false
$quiet = 0 # polls without a run, or with one that isn't waiting for the approval
while ($true) {
    Start-Sleep -Seconds 10
    $run = gh run list --workflow build.yml --commit $sha --event push --branch $tag --limit 1 `
        --json databaseId,status,conclusion,url 2>$null | ConvertFrom-Json | Select-Object -First 1
    if ($run.status -eq 'completed') {
        if ($run.conclusion -eq 'success') { break }
        gh release view $tag --json tagName 2>$null | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "The build of $tag is '$($run.conclusion)' and $tag isn't published: $($run.url)" }
        # Published, but a later step failed, such as updating the website: still archive it.
        Write-Warning "$tag is published, but its build is '$($run.conclusion)': $($run.url). If the website failed, run: gh workflow run website.yml --ref main"
        break
    }
    if ($run.status -eq 'waiting') {
        if (-not $told) {
            $told = $true
            Write-Host "$tag is built, signed, and tested, and nothing is published yet."
            Write-Host "Get the signed APK:   gh run download $($run.databaseId) -n UpDroid-apk -D <folder>"
            $environment = gh api 'repos/{owner}/{repo}/environments/release' --jq '.id'
            Write-Host "Its page:             $($run.url)"
            Write-Host "Only after the owner's answer (state=approved or state=rejected):"
            Write-Host "  gh api -X POST 'repos/{owner}/{repo}/actions/runs/$($run.databaseId)/pending_deployments' -F 'environment_ids[]=$environment' -f state=approved -f comment='$tag'"
            Write-Host "If you reject it, see CLAUDE.md, Releases."
            Write-Host "This window can be closed: after the approval, run scripts/archive-release.ps1 $tag"
        }
        $quiet = 0 # publishing gets its own time after the approval
        continue
    }
    if (++$quiet -gt 360) { throw "The build of $tag didn't finish in an hour; check the Build APK run for the tag" }
}
gh release view $tag --json url --jq .url
if ($LASTEXITCODE -ne 0) { throw "Release $tag didn't appear; check the Build APK run for the tag" }

& (Join-Path $PSScriptRoot 'archive-release.ps1') $tag
