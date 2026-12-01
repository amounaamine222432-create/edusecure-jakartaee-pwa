
param(
    [Parameter(Mandatory=$true)][string]$RunId,
    [switch]$SimulateFailure
)

$ErrorActionPreference = "Stop"

$repo = "amounaamine222432-create/edusecure-jakartaee-pwa"
$root = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..")).Path
$configFile = Join-Path $root "deployment\wildfly\dev\edusecure-dev.properties"
$artifactRoot = Join-Path $root "deployment\artifacts\run-$RunId"
$apiDir = Join-Path $artifactRoot "api"
$pwaDir = Join-Path $artifactRoot "pwa"
$wildfly = "C:\wildfly-42.0.0.Final"

Write-Host "[1/5] Verifying GitHub Actions workflow"

$runJson = & gh run view $RunId --repo $repo --json conclusion,status,event,headBranch,headSha
if ($LASTEXITCODE -ne 0) {
    throw "Unable to verify GitHub Actions"
}

$run = $runJson | ConvertFrom-Json
if ($run.status -ne "completed" -or $run.conclusion -ne "success") {
    throw "GitHub Actions workflow did not succeed"
}
if ($run.event -ne "push" -or $run.headBranch -ne "main") {
    throw "Workflow source is not authorized"
}

$localSha = (& git -C $root rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $localSha -ne $run.headSha) {
    throw "Local commit does not match the verified workflow"
}
Write-Host "Verified workflow: $($run.headSha)"

Write-Host "[2/5] Verifying artifacts"
Write-Host "Downloading GitHub Actions artifacts..."

New-Item -ItemType Directory -Force $apiDir | Out-Null
New-Item -ItemType Directory -Force $pwaDir | Out-Null

Get-ChildItem -LiteralPath $apiDir -Force | Remove-Item -Recurse -Force
Get-ChildItem -LiteralPath $pwaDir -Force | Remove-Item -Recurse -Force

& gh run download $RunId --repo $repo --name "edusecure-api-war" --dir $apiDir
if ($LASTEXITCODE -ne 0) {
    throw "WAR download failed"
}
& gh run download $RunId --repo $repo --name "edusecure-pwa" --dir $pwaDir
if ($LASTEXITCODE -ne 0) {
    throw "PWA download failed"
}
Write-Host "CI artifacts downloaded"

$warFiles = @(Get-ChildItem -LiteralPath $apiDir -Filter "*.war" -File)
if ($warFiles.Count -ne 1) {
    throw "Exactly one WAR is expected"
}
$war = $warFiles[0].FullName

if (-not (Test-Path (Join-Path $pwaDir "index.html") -PathType Leaf)) {
    throw "Incomplete PWA: index.html is missing"
}
if (-not (Test-Path (Join-Path $pwaDir "manifest.json") -PathType Leaf)) {
    throw "Incomplete PWA: manifest.json is missing"
}

# Verify PWA files against the authorized Git commit.
Write-Host "Verifying PWA integrity..."

$trackedFiles = @(& git -C $root ls-files -- frontend/pwa)
if ($LASTEXITCODE -ne 0 -or $trackedFiles.Count -eq 0) {
    throw "Unable to retrieve PWA files tracked by Git"
}

$expected = @{}

foreach ($trackedFile in $trackedFiles) {
    if (-not $trackedFile.StartsWith("frontend/pwa/")) {
        throw "Unexpected PWA path: $trackedFile"
    }

    $relative = $trackedFile.Substring("frontend/pwa/".Length)
    $expected[$relative] = $true
    $downloaded = Join-Path $pwaDir ($relative.Replace('/', '\'))

    if (-not (Test-Path -LiteralPath $downloaded -PathType Leaf)) {
        throw "SECURITY: missing PWA file: $relative"
    }

    $expectedHash = (& git -C $root rev-parse "HEAD:$trackedFile").Trim()
    if ($LASTEXITCODE -ne 0 -or
        $expectedHash -notmatch '^(?:[0-9a-fA-F]{40}|[0-9a-fA-F]{64})$') {
        throw "SECURITY: invalid Git object: $relative"
    }

    # Apply Git filters, including LF/CRLF normalization.
    $actualHash = (& git -C $root hash-object "--path=$trackedFile" -- $downloaded).Trim()
    if ($LASTEXITCODE -ne 0 -or $actualHash -ne $expectedHash) {
        throw "SECURITY: modified PWA file: $relative"
    }
}

foreach ($file in (Get-ChildItem -LiteralPath $pwaDir -Recurse -File)) {
    $relative = $file.FullName.Substring($pwaDir.Length + 1).Replace('\', '/')
    if (-not $expected.ContainsKey($relative)) {
        throw "SECURITY: unexpected additional PWA file: $relative"
    }
}

Write-Host "PWA integrity verified"

$warHash = (Get-FileHash -LiteralPath $war -Algorithm SHA256).Hash
Write-Host "WAR : $($warFiles[0].Name)"
Write-Host "SHA256 local : $warHash"

# Verify the WAR's SLSA attestation.
Write-Host "Verifying GitHub attestation..."

& gh attestation verify $war `
    --repo $repo `
    --source-ref "refs/heads/main" `
    --source-digest $run.headSha `
    --signer-workflow "$repo/.github/workflows/ci.yml"

if ($LASTEXITCODE -ne 0) {
    throw "SECURITY: invalid WAR attestation - deployment is forbidden"
}
Write-Host "WAR attestation verified"

Write-Host "[3/5] Loading DEV configuration"

if (-not (Test-Path -LiteralPath $configFile -PathType Leaf)) {
    throw "DEV configuration not found"
}

$config = @{}

Get-Content -LiteralPath $configFile | ForEach-Object {
    $line = $_.Trim().TrimStart([char]0xFEFF)

    if ($line -match '^([^#=\s]+)\s*=(.*)$') {
        $config[$matches[1]] = $matches[2].Trim()
    }
}

if ($config["wildfly.host"] -ne "127.0.0.1") {
    throw "Only local WildFly is authorized"
}
if ($config["api.context"] -ne "/") {
    throw "Contexte API incorrect"
}
if ($config["api.aliases"] -ne "api.edusecure.local" -or
    $config["host.aliases"] -ne "app.edusecure.local") {
    throw "Invalid DEV domains"
}

$pwaTarget = $config["host.path"]
if (($pwaTarget -replace '\\', '/') -ne "C:/edusecure/pwa") {
    throw "PWA destination is not authorized"
}

$managementPort = $config["wildfly.management.port"]
$httpPort = $config["wildfly.http.port"]

if ($managementPort -notmatch '^\d+$' -or $httpPort -notmatch '^\d+$') {
    throw "Ports WildFly invalides"
}

Write-Host "[4/5] Backing up and deploying to WildFly DEV"

$cli = Join-Path $wildfly "bin\jboss-cli.bat"
if (-not (Test-Path -LiteralPath $cli -PathType Leaf)) {
    throw "WildFly CLI not found"
}

$stagingDir = "C:\edusecure\deploy"
$backupRoot = "C:\edusecure\backups"
$stagedWar = Join-Path $stagingDir "edusecure-api-1.0.0-SNAPSHOT.war"

New-Item -ItemType Directory -Force $stagingDir | Out-Null
New-Item -ItemType Directory -Force $backupRoot | Out-Null

if (-not (Test-Path -LiteralPath $stagedWar -PathType Leaf)) {
    throw "Previous WAR is missing: rollback is impossible"
}
if (-not (Test-Path (Join-Path $pwaTarget "index.html") -PathType Leaf)) {
    throw "Previous PWA is missing: rollback is impossible"
}

# Create a unique backup.
$backupId = (Get-Date -Format "yyyyMMdd-HHmmss") + "-" +
    [guid]::NewGuid().ToString("N").Substring(0, 8)

$backupDir = Join-Path $backupRoot $backupId
$backupPwa = Join-Path $backupDir "pwa"
$backupWar = Join-Path $backupDir "edusecure-api-previous.war"

New-Item -ItemType Directory -Force $backupPwa | Out-Null

Copy-Item -LiteralPath $stagedWar -Destination $backupWar -Force
Copy-Item -Path (Join-Path $pwaTarget "*") `
    -Destination $backupPwa -Recurse -Force

$previousHash = (Get-FileHash -LiteralPath $stagedWar -Algorithm SHA256).Hash
$backupHash = (Get-FileHash -LiteralPath $backupWar -Algorithm SHA256).Hash

if ($previousHash -ne $backupHash) {
    throw "Backup WAR integrity check failed"
}

Write-Host "Backup created: $backupDir"

function Test-EduSecure {
    param([string]$Port)

    $apiUrl = "https://api.edusecure.local:$Port/api/health"
    $pwaUrl = "https://app.edusecure.local:$Port/"

    $response = & curl.exe --silent --show-error --fail `
        --noproxy "*" --cacert "C:\edusecure\tls\edusecure-dev.crt" --tlsv1.3 --tls-max 1.3 $apiUrl

    if ($LASTEXITCODE -ne 0) {
        throw "API is unavailable"
    }

    $health = $response | ConvertFrom-Json

    if ($health.status -ne "UP" -or
        $health.application -ne "EduSecure") {
        throw "Invalid API response"
    }

    & curl.exe --silent --show-error --fail `
        --noproxy "*" --cacert "C:\edusecure\tls\edusecure-dev.crt" --tlsv1.3 --tls-max 1.3 -o NUL $pwaUrl

    if ($LASTEXITCODE -ne 0) {
        throw "PWA is unavailable"
    }
}

$deploymentStarted = $false

try {
    $deploymentStarted = $true

    # Install the new PWA.
    New-Item -ItemType Directory -Force $pwaTarget | Out-Null

    Get-ChildItem -LiteralPath $pwaTarget -Force |
        Remove-Item -Recurse -Force

    Copy-Item -Path (Join-Path $pwaDir "*") `
        -Destination $pwaTarget -Recurse -Force

    # Copy the WAR to a path without spaces.
    Copy-Item -LiteralPath $war -Destination $stagedWar -Force

    $stagedHash = (Get-FileHash -LiteralPath $stagedWar -Algorithm SHA256).Hash

    if ($stagedHash -ne $warHash) {
        throw "WAR integrity check failed after copying"
    }

    Write-Host "Copied WAR integrity verified"

    # Deploy the WAR to WildFly.
    $cliWarPath = $stagedWar.Replace('\', '/')

    & $cli "--connect" `
        "--controller=127.0.0.1:$managementPort" `
        "--command=deploy $cliWarPath --force"

    if ($LASTEXITCODE -ne 0) {
        throw "WAR deployment failed"
    }

    # The only simulated failure, triggered after deployment.
    if ($SimulateFailure.IsPresent) {
        Write-Host "TEST : declenchement volontaire du rollback"
        throw "TEST: simulated failure after deployment"
    }

    Write-Host "[5/5] Verifying services"
    Test-EduSecure -Port 8443

    Write-Host ""
    Write-Host "CI DEPLOYMENT SUCCEEDED"
    Write-Host "Previous backup: $backupDir"
}
catch {
    $initialError = $_.Exception.Message
    Write-Host "FAILURE: $initialError"

    if ($deploymentStarted) {
        Write-Host "ROLLBACK IN PROGRESS..."

        try {
            # Restore the previous PWA.
            Get-ChildItem -LiteralPath $pwaTarget -Force |
                Remove-Item -Recurse -Force

            Copy-Item -Path (Join-Path $backupPwa "*") `
                -Destination $pwaTarget -Recurse -Force

            # Restore the previous WAR.
            Copy-Item -LiteralPath $backupWar `
                -Destination $stagedWar -Force

            $restoreHash = (Get-FileHash -LiteralPath $stagedWar -Algorithm SHA256).Hash

            if ($restoreHash -ne $backupHash) {
                throw "Restored WAR integrity check failed"
            }

            $restorePath = $stagedWar.Replace('\', '/')

            & $cli "--connect" `
                "--controller=127.0.0.1:$managementPort" `
                "--command=deploy $restorePath --force"

            if ($LASTEXITCODE -ne 0) {
                throw "WildFly restoration failed"
            }

            Test-EduSecure -Port 8443
            Write-Host "ROLLBACK SUCCEEDED"
        }
        catch {
            Write-Host "ROLLBACK FAILED: $($_.Exception.Message)"
            throw "Deployment and restoration failed"
        }
    }

    throw "Deployment cancelled: $initialError"
}
