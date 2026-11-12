[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('prepare', 'inspect', 'verify', 'rollback')]
    [string]$Action,
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[A-Za-z0-9][A-Za-z0-9._-]{0,47}$')]
    [string]$Id,
    [string]$ApprovedPatchSha256,
    [switch]$ConfirmRollback
)

$ErrorActionPreference = 'Stop'
$workbench = [IO.Path]::GetFullPath($PSScriptRoot)
$project = [IO.Path]::GetFullPath((Join-Path $workbench '..'))
$candidateRoot = [IO.Path]::GetFullPath((Join-Path $workbench 'candidates'))
$baselineRoot = [IO.Path]::GetFullPath((Join-Path $workbench 'baselines'))
$resultRoot = [IO.Path]::GetFullPath((Join-Path $workbench 'results'))
$candidate = [IO.Path]::GetFullPath((Join-Path $candidateRoot $Id))
$baseline = [IO.Path]::GetFullPath((Join-Path $baselineRoot $Id))
$results = [IO.Path]::GetFullPath((Join-Path $resultRoot $Id))
$metadataPath = Join-Path $candidate '.t1000-candidate.json'
$allowedPrefixes = @('app/src/main/java/', 'app/src/test/java/')

function Assert-ContainedPath([string]$Path, [string]$Parent) {
    $full = [IO.Path]::GetFullPath($Path)
    $prefix = [IO.Path]::GetFullPath($Parent).TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if (!$full.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw "Refusing path outside the expected workbench directory: $full"
    }
    return $full
}

function Invoke-Git([string]$WorkingDirectory, [string[]]$GitArgs) {
    $output = & git -C $WorkingDirectory @GitArgs 2>&1
    $exitCode = $LASTEXITCODE
    if ($exitCode -ne 0) { throw "git $($GitArgs -join ' ') failed (exit $exitCode): $($output -join [Environment]::NewLine)" }
    return $output
}

function Read-Metadata([switch]$SkipFingerprint) {
    if (!(Test-Path -LiteralPath $metadataPath -PathType Leaf)) { throw "Candidate '$Id' does not exist. Prepare it first." }
    $meta = Get-Content -LiteralPath $metadataPath -Raw | ConvertFrom-Json
    if ($meta.id -ne $Id) { throw 'Candidate metadata ID does not match the requested ID.' }
    if (!$SkipFingerprint -and $meta.projectFingerprint -ne (Get-ProjectFingerprint)) { throw 'The project source changed since this candidate snapshot was created. Prepare a fresh candidate.' }
    return $meta
}

function Get-ProjectFingerprint {
    $paths = [Collections.Generic.List[string]]::new()
    foreach ($relative in @('build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat', 'local.properties')) {
        $file = Join-Path $project $relative
        if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Required project file missing: $relative" }
        $paths.Add($file)
    }
    foreach ($directory in @('app', 'gradle')) {
        $root = Join-Path $project $directory
        Get-ChildItem -LiteralPath $root -Recurse -File | ForEach-Object {
            $relative = $_.FullName.Substring($root.Length + 1).Replace('\', '/')
            $segments = $relative.Split('/')
            if ($segments | Where-Object { $_ -in @('build', '.gradle', '.kotlin', '.cxx', '.externalNativeBuild') }) { return }
            $paths.Add($_.FullName)
        }
    }
    $hashes = foreach ($file in ($paths | Sort-Object -Unique)) {
        $relative = $file.Substring($project.Length + 1).Replace('\', '/')
        "$relative=$((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash)"
    }
    $joined = $hashes -join "`n"
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return [Convert]::ToHexString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($joined))) }
    finally { $sha.Dispose() }
}

function Get-ChangedSourcePaths([string]$BaseCommit) {
    $changed = @(& git -C $candidate diff --name-only $BaseCommit -- 2>$null)
    if ($LASTEXITCODE -ne 0) { throw 'Could not read candidate changes.' }
    $untracked = @(& git -C $candidate ls-files --others --exclude-standard -- 2>$null)
    if ($LASTEXITCODE -ne 0) { throw 'Could not read untracked candidate files.' }
    $paths = @($changed + $untracked | Where-Object { ![string]::IsNullOrWhiteSpace($_) } | Sort-Object -Unique)
    if ($paths.Count -eq 0) { throw 'The candidate has no changes to inspect.' }
    foreach ($path in $paths) {
        $normalized = $path.Replace('\', '/')
        $segments = @($normalized.Split('/', [StringSplitOptions]::RemoveEmptyEntries))
        if ($segments -contains '.' -or $segments -contains '..') {
            throw "Candidate source paths must not contain traversal segments: $normalized"
        }
        if (!($allowedPrefixes | Where-Object { $normalized.StartsWith($_, [StringComparison]::OrdinalIgnoreCase) }) -or
            $normalized -notmatch '\.(kt|java)$') {
            throw "Candidate changes are restricted to Kotlin/Java app and unit-test source files. Disallowed: $normalized"
        }
        $full = [IO.Path]::GetFullPath((Join-Path $candidate $normalized))
        $candidatePrefix = $candidate.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
        if (!$full.StartsWith($candidatePrefix, [StringComparison]::OrdinalIgnoreCase)) {
            throw "Candidate source path resolves outside its isolated checkout: $normalized"
        }
        $resolvedRelative = $full.Substring($candidatePrefix.Length).Replace('\', '/')
        if (!($allowedPrefixes | Where-Object { $resolvedRelative.StartsWith($_, [StringComparison]::OrdinalIgnoreCase) })) {
            throw "Candidate source path resolves outside the allowed Kotlin/Java directories: $normalized"
        }
        $current = $candidate
        foreach ($segment in $segments) {
            $current = Join-Path $current $segment
            $item = Get-Item -LiteralPath $current -Force -ErrorAction SilentlyContinue
            if ($item -and ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
                throw "Reparse points are not allowed in candidate source paths: $normalized"
            }
        }
    }
    return $paths
}

function Save-CandidatePatch([string]$BaseCommit) {
    New-Item -ItemType Directory -Force -Path $results | Out-Null
    $paths = Get-ChangedSourcePaths $BaseCommit
    $candidatePatch = Join-Path $results 'candidate.patch'
    $diff = @(& git -C $candidate diff --no-color --binary $BaseCommit -- $paths 2>$null)
    if ($LASTEXITCODE -ne 0) { throw 'Could not export the candidate patch.' }
    $diff | Set-Content -LiteralPath $candidatePatch -Encoding utf8
    # Add untracked source files to the diff as intent-to-add, then regenerate the complete patch.
    $untracked = @(& git -C $candidate ls-files --others --exclude-standard -- $paths 2>$null)
    if ($untracked.Count -gt 0) {
        & git -C $candidate add -N -- $untracked
        if ($LASTEXITCODE -ne 0) { throw 'Could not stage candidate files for diff inspection.' }
        $diff = @(& git -C $candidate diff --no-color --binary $BaseCommit -- $paths 2>$null)
        if ($LASTEXITCODE -ne 0) { throw 'Could not export the complete candidate patch.' }
        $diff | Set-Content -LiteralPath $candidatePatch -Encoding utf8
    }
    $hash = (Get-FileHash -LiteralPath $candidatePatch -Algorithm SHA256).Hash
    $review = [ordered]@{
        candidateId = $Id
        baselineCommit = $BaseCommit
        createdAt = (Get-Date).ToString('o')
        patchSha256 = $hash
        changedFiles = $paths
        reviewed = $false
    }
    $review | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $results 'review.json') -Encoding utf8
    return $review
}

function Assert-ApprovedCandidatePatch([string]$BaseCommit, [string]$ExpectedSha256) {
    $currentReview = Save-CandidatePatch $BaseCommit
    if ($currentReview.patchSha256 -ne $ExpectedSha256) {
        throw "Candidate source changed during verification. Expected patch SHA-256 $ExpectedSha256, found $($currentReview.patchSha256)."
    }
    return $currentReview
}

function Get-TestSummary([string]$ProjectDirectory) {
    $resultDirectory = Join-Path $ProjectDirectory 'app/build/test-results/testDebugUnitTest'
    if (!(Test-Path -LiteralPath $resultDirectory -PathType Container)) { throw 'Gradle did not produce unit test results.' }
    $totals = [ordered]@{ tests = 0; failures = 0; errors = 0; skipped = 0 }
    $files = Get-ChildItem -LiteralPath $resultDirectory -Filter '*.xml' -File
    foreach ($file in $files) {
        [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw
        $suites = if ($xml.DocumentElement.LocalName -eq 'testsuite') { @($xml.DocumentElement) } else { @($xml.testsuites.testsuite) }
        foreach ($suite in $suites) {
            foreach ($key in @('tests', 'failures', 'errors', 'skipped')) { $totals[$key] += [int]$suite.GetAttribute($key) }
        }
    }
    return [pscustomobject]$totals
}

function Invoke-CandidateBuild([string]$ProjectDirectory, [string]$Label) {
    $log = Join-Path $results "$Label-build.log"
    Push-Location $ProjectDirectory
    $savedEnvironment = @{}
    $environmentCaptured = $false
    try {
        foreach ($entry in Get-ChildItem Env:) { $savedEnvironment[$entry.Name] = $entry.Value }
        $environmentCaptured = $true
        $keep = @('SYSTEMROOT', 'WINDIR', 'COMSPEC', 'TEMP', 'TMP', 'USERPROFILE', 'HOMEDRIVE', 'HOMEPATH', 'JAVA_HOME', 'ANDROID_HOME', 'ANDROID_SDK_ROOT', 'GRADLE_USER_HOME', 'PATH', 'PATHEXT', 'PROCESSOR_ARCHITECTURE', 'NUMBER_OF_PROCESSORS', 'OS')
        foreach ($entry in Get-ChildItem Env:) { if ($entry.Name -notin $keep) { Remove-Item "Env:$($entry.Name)" -ErrorAction SilentlyContinue } }

        if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
            $jdk = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
            if (!$jdk) { throw 'Set JAVA_HOME to a Java 17 JDK before verifying candidates.' }
            $env:JAVA_HOME = $jdk.FullName
        }
        $env:PATH = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:SYSTEMROOT + '\System32;' + $env:SYSTEMROOT
        $env:GRADLE_USER_HOME = Join-Path $project '.gradle-aura-build'
        New-Item -ItemType Directory -Force -Path $env:GRADLE_USER_HOME | Out-Null
        $env:ANDROID_HOME = Join-Path $env:USERPROFILE 'AppData\Local\Android\Sdk'
        $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

        & .\gradlew.bat --no-daemon '-Pkotlin.compiler.execution.strategy=in-process' :app:testDebugUnitTest :app:assembleDebug 2>&1 | Tee-Object -FilePath $log
        $exitCode = $LASTEXITCODE
        if ($exitCode -ne 0) { throw "$Label build failed (exit $exitCode). See $log" }
        $summary = Get-TestSummary $ProjectDirectory
        $apk = Join-Path $ProjectDirectory 'app/build/outputs/apk/debug/app-debug.apk'
        if (!(Test-Path -LiteralPath $apk -PathType Leaf)) { throw "$Label build did not produce the debug APK." }
        return [pscustomobject]@{
            label = $Label
            tests = $summary.tests
            failures = $summary.failures
            errors = $summary.errors
            skipped = $summary.skipped
            apkSha256 = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
        }
    }
    finally {
        Pop-Location
        if ($environmentCaptured) {
            foreach ($name in @((Get-ChildItem Env:).Name)) { Remove-Item "Env:$name" -ErrorAction SilentlyContinue }
            foreach ($name in $savedEnvironment.Keys) { Set-Item "Env:$name" $savedEnvironment[$name] }
        }
    }
}

switch ($Action) {
    'prepare' {
        Assert-ContainedPath $candidate $candidateRoot | Out-Null
        if (Test-Path -LiteralPath $candidate) { throw "Candidate already exists: $candidate" }
        New-Item -ItemType Directory -Force -Path $candidateRoot | Out-Null
        New-Item -ItemType Directory -Force -Path $candidate | Out-Null
        foreach ($relative in @('app', 'gradle')) {
            $source = Join-Path $project $relative
            $destination = Join-Path $candidate $relative
            $copyOutput = & robocopy $source $destination /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /XD build .gradle .kotlin .cxx .externalNativeBuild /XF '*.iml' 2>&1
            if ($LASTEXITCODE -ge 8) { throw "Could not copy $relative into the isolated candidate workspace." }
        }
        foreach ($relative in @('build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradlew', 'gradlew.bat', 'local.properties')) {
            $source = Join-Path $project $relative
            if (Test-Path -LiteralPath $source -PathType Leaf) { Copy-Item -LiteralPath $source -Destination $candidate }
        }
        @('/.gradle/', '/.kotlin/', '/build/', '/**/build/', '/local.properties', '/.t1000-candidate.json') |
            Set-Content -LiteralPath (Join-Path $candidate '.gitignore') -Encoding utf8
        @('* text=auto eol=lf', '*.bat text eol=crlf') |
            Set-Content -LiteralPath (Join-Path $candidate '.gitattributes') -Encoding ascii
        @(
            '# Isolated T1000 Android candidate',
            '',
            'This workspace is a source snapshot. The working Android project is never edited by this candidate tool.',
            'Edit only app/src/main/java or app/src/test/java Kotlin/Java files.',
            'Use Action=inspect to create a reviewable patch and SHA-256; review it before Action=verify.',
            'Action=verify requires the exact reviewed patch hash and builds/tests both the baseline and candidate.',
            'No APK is installed, published, merged, or deployed by this tool.',
            'Rollback with Action=rollback -ConfirmRollback to restore this candidate copy to its baseline commit.'
        ) | Set-Content -LiteralPath (Join-Path $candidate 'README-candidate.md') -Encoding utf8

        & git -C $candidate init | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Could not initialize the isolated candidate history.' }
        & git -C $candidate checkout -b "codex/candidate/$Id" | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Could not create the candidate branch.' }
        & git -C $candidate config core.autocrlf false
        if ($LASTEXITCODE -ne 0) { throw 'Could not configure isolated candidate line endings.' }
        & git -C $candidate add --all
        if ($LASTEXITCODE -ne 0) { throw 'Could not stage the baseline snapshot.' }
        & git -C $candidate -c user.name='Aura Candidate Baseline' -c user.email='aura-candidate@localhost.invalid' commit -m 'Snapshot T1000 Android baseline' | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Could not save the baseline snapshot.' }
        $baseCommit = (& git -C $candidate rev-parse HEAD).Trim()
        $fingerprint = Get-ProjectFingerprint
        [ordered]@{ id = $Id; baselineCommit = $baseCommit; projectFingerprint = $fingerprint; createdAt = (Get-Date).ToString('o') } |
            ConvertTo-Json | Set-Content -LiteralPath $metadataPath -Encoding utf8
        Write-Output "Prepared isolated candidate: $candidate"
        Write-Output "Baseline commit: $baseCommit"
        Write-Output 'Next: edit only app/src/main/java or app/src/test/java, then run Action=inspect. No app source was changed.'
    }
    'inspect' {
        Assert-ContainedPath $candidate $candidateRoot | Out-Null
        $metadata = Read-Metadata
        $review = Save-CandidatePatch $metadata.baselineCommit
        Write-Output "Review patch: $(Join-Path $results 'candidate.patch')"
        Write-Output "Changed files: $($review.changedFiles -join ', ')"
        Write-Output "Patch SHA-256: $($review.patchSha256)"
        Write-Output 'No build, test, install, merge, or deploy was run. Review this exact patch before approving verification.'
    }
    'verify' {
        Assert-ContainedPath $candidate $candidateRoot | Out-Null
        Assert-ContainedPath $baseline $baselineRoot | Out-Null
        Assert-ContainedPath $results $resultRoot | Out-Null
        $metadata = Read-Metadata
        $review = Save-CandidatePatch $metadata.baselineCommit
        if ([string]::IsNullOrWhiteSpace($ApprovedPatchSha256) -or $ApprovedPatchSha256 -ne $review.patchSha256) {
            throw "Verification requires the exact reviewed patch hash. Current patch SHA-256: $($review.patchSha256)"
        }
        $approvedHash = $review.patchSha256
        if (!(Test-Path -LiteralPath $results -PathType Container)) { New-Item -ItemType Directory -Force -Path $results | Out-Null }
        if (Test-Path -LiteralPath $baseline) { throw "Baseline worktree already exists: $baseline" }
        Invoke-Git $candidate @('worktree', 'add', '--detach', $baseline, $metadata.baselineCommit) | Out-Null
        try {
            $baselineBuild = Invoke-CandidateBuild $baseline 'baseline'
            $review = Assert-ApprovedCandidatePatch $metadata.baselineCommit $approvedHash
            $candidateBuild = Invoke-CandidateBuild $candidate 'candidate'
            $review = Assert-ApprovedCandidatePatch $metadata.baselineCommit $approvedHash
            if ($baselineBuild.failures -ne 0 -or $baselineBuild.errors -ne 0) { throw 'Baseline tests are not clean; candidate comparison is invalid.' }
            if ($candidateBuild.failures -ne 0 -or $candidateBuild.errors -ne 0) { throw 'Candidate tests failed; it is not eligible for release.' }
            if ($candidateBuild.tests -lt $baselineBuild.tests) { throw 'Candidate removed or lost tests compared with the baseline.' }
            $report = @"
# T1000 Android candidate verification: $Id

Reviewed patch SHA-256: $($review.patchSha256)
Baseline commit: $($metadata.baselineCommit)
Changed files: $($review.changedFiles -join ', ')

| Build | Tests | Failures | Errors | Skipped | Debug APK SHA-256 |
|---|---:|---:|---:|---:|---|
| Baseline | $($baselineBuild.tests) | $($baselineBuild.failures) | $($baselineBuild.errors) | $($baselineBuild.skipped) | $($baselineBuild.apkSha256) |
| Candidate | $($candidateBuild.tests) | $($candidateBuild.failures) | $($candidateBuild.errors) | $($candidateBuild.skipped) | $($candidateBuild.apkSha256) |

Result: tests and debug packaging passed for the baseline and candidate. No APK was installed, merged, or deployed.
"@
            $report | Set-Content -LiteralPath (Join-Path $results 'verification.md') -Encoding utf8
            $review.reviewed = $true
            $review.verifiedAt = (Get-Date).ToString('o')
            $review | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $results 'review.json') -Encoding utf8
            Write-Output (Get-Content -LiteralPath (Join-Path $results 'verification.md') -Raw)
        }
        catch {
            $_ | Out-String | Set-Content -LiteralPath (Join-Path $results 'verification-error.txt') -Encoding utf8
            throw
        }
    }
    'rollback' {
        if (!$ConfirmRollback) { throw 'Rollback resets candidate-only changes. Re-run with -ConfirmRollback after reviewing the candidate diff.' }
        Assert-ContainedPath $candidate $candidateRoot | Out-Null
        $metadata = Read-Metadata -SkipFingerprint
        Invoke-Git $candidate @('reset', '--hard', $metadata.baselineCommit) | Out-Null
        Invoke-Git $candidate @('clean', '-fd', '--', 'app/src/main/java', 'app/src/test/java') | Out-Null
        Write-Output "Candidate '$Id' restored to baseline. The original Android project and saved verification results were not changed."
    }
}
