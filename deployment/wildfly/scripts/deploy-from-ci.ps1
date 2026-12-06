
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
& gh run download $RunId --repo $repo --name "edusecure-pwa-war" --dir $pwaDir
if ($LASTEXITCODE -ne 0) {
    throw "PWA download failed"
}
Write-Host "CI artifacts downloaded"

$pwaWarFiles = @(Get-ChildItem -LiteralPath $pwaDir -Filter "*.war" -File)

if ($pwaWarFiles.Count -ne 1) {
    throw "Exactly one PWA WAR is expected"
}

$pwaWar = $pwaWarFiles[0].FullName

if ($pwaWarFiles[0].Name -ne "edusecure-pwa-1.0.0-SNAPSHOT.war") {
    throw "Unexpected PWA WAR filename"
}

& gh attestation verify $pwaWar `
    --repo $repo `
    --source-ref "refs/heads/main" `
    --source-digest $run.headSha `
    --signer-workflow "$repo/.github/workflows/ci.yml"

if ($LASTEXITCODE -ne 0) {
    throw "SECURITY: invalid PWA WAR attestation"
}

$pwaWarHash = (Get-FileHash -LiteralPath $pwaWar -Algorithm SHA256).Hash

Write-Host "PWA WAR attestation verified"
Write-Host "PWA WAR SHA256: $pwaWarHash"



$warFiles = @(Get-ChildItem -LiteralPath $apiDir -Filter "*.war" -File)
if ($warFiles.Count -ne 1) {
    throw "Exactly one WAR is expected"
}
$war = $warFiles[0].FullName


# Verify the public resources inside the attested PWA WAR.

Add-Type -AssemblyName System.IO.Compression.FileSystem


$expected = @{}

$trackedFiles = @(& git -C $root ls-tree -r --name-only $localSha -- frontend/pwa)

if ($LASTEXITCODE -ne 0 -or $trackedFiles.Count -eq 0) {
    throw "Unable to retrieve approved PWA resources"
}

foreach ($trackedFile in $trackedFiles) {
    $relative = $trackedFile.Substring("frontend/pwa/".Length)

    $expectedHash = (& git -C $root rev-parse "${localSha}:$trackedFile").Trim()

    if ($LASTEXITCODE -ne 0 -or
        $expectedHash -notmatch '^(?:[0-9a-fA-F]{40}|[0-9a-fA-F]{64})$') {
        throw "Invalid approved Git object"
    }

    $expected[$relative] = $expectedHash
}

$archive = [System.IO.Compression.ZipFile]::OpenRead($pwaWar)

try {
    $seen = @{}

    foreach ($entry in $archive.Entries) {
        $name = $entry.FullName

        if ($name.EndsWith("/")) {
            continue
        }

        if ($seen.ContainsKey($name)) {
            throw "Duplicate WAR entry: $name"
        }

        $seen[$name] = $true

        if ($name.StartsWith("META-INF/") -or
            $name.StartsWith("WEB-INF/")) {
            continue
        }

        if (-not $expected.ContainsKey($name)) {
            throw "Unexpected PWA resource: $name"
        }


        $tempFile = [System.IO.Path]::GetTempFileName()

        try {
            $stream = $entry.Open()

            try {
                $output = [System.IO.File]::Create($tempFile)

                try {
                    $stream.CopyTo($output)
                }
                finally {
                    $output.Dispose()
                }
            }
            finally {
                $stream.Dispose()
            }

            $actual = (& git -C $root hash-object --no-filters -- $tempFile).Trim()

            if ($LASTEXITCODE -ne 0) {
                throw "Unable to hash WAR resource"
            }
        }
        finally {
            Remove-Item -LiteralPath $tempFile -Force
        }

        if ($actual -ne $expected[$name]) {
            throw "PWA resource integrity mismatch: $name"
        }
    }

    foreach ($name in $expected.Keys) {
        if (-not $seen.ContainsKey($name)) {
            throw "Missing PWA resource: $name"
        }
    }

    foreach ($name in @("WEB-INF/web.xml", "WEB-INF/jboss-web.xml")) {
        if (-not $seen.ContainsKey($name)) {
            throw "Missing deployment descriptor: $name"
        }
    }
}
finally {
    $archive.Dispose()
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

$stagedPwaWar = Join-Path $stagingDir "edusecure-pwa-1.0.0-SNAPSHOT.war"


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

$backupPwaWar = Join-Path $backupDir "edusecure-pwa-previous.war"

$previousPwaWarExists = Test-Path -LiteralPath $stagedPwaWar -PathType Leaf


New-Item -ItemType Directory -Force $backupPwa | Out-Null

Copy-Item -LiteralPath $stagedWar -Destination $backupWar -Force
Copy-Item -Path (Join-Path $pwaTarget "*") `
    -Destination $backupPwa -Recurse -Force

$previousHash = (Get-FileHash -LiteralPath $stagedWar -Algorithm SHA256).Hash
$backupHash = (Get-FileHash -LiteralPath $backupWar -Algorithm SHA256).Hash

if ($previousHash -ne $backupHash) {
    throw "Backup WAR integrity check failed"
}


if ($previousPwaWarExists) {
    Copy-Item -LiteralPath $stagedPwaWar -Destination $backupPwaWar -Force

    $previousPwaHash = (Get-FileHash -LiteralPath $stagedPwaWar -Algorithm SHA256).Hash

    $backupPwaHash = (Get-FileHash -LiteralPath $backupPwaWar -Algorithm SHA256).Hash

    if ($previousPwaHash -ne $backupPwaHash) {
        throw "Backup PWA WAR integrity check failed"
    }

    Write-Host "PWA WAR backup integrity verified"
}
else {
    Write-Host "First PWA WAR migration: legacy static backup retained"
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


$hostMigrationAttempted = $false

$migrationCli = Join-Path $root "deployment\wildfly\dev\migrate-pwa-host.cli"

$rollbackHostCli = Join-Path $root "deployment\wildfly\dev\rollback-pwa-host.cli"

foreach ($file in @($migrationCli, $rollbackHostCli)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "Missing migration script: $file"
    }
}

$deploymentStarted = $false

try {

    # Validate WildFly state before any deployment mutation.

    $deploymentInfo = & $cli "--connect" `
        "--controller=127.0.0.1:$managementPort" `
        "--command=deployment-info"

    if ($LASTEXITCODE -ne 0) {
        throw "Unable to inspect active WildFly deployments"
    }

    $deploymentText = $deploymentInfo -join "`n"

    if ($deploymentText -notmatch '(?m)^\s*edusecure-api-1\.0\.0-SNAPSHOT\.war\s') {
        throw "Previous API deployment not found"
    }

    $activePwa = $deploymentText -match '(?m)^\s*edusecure-pwa-1\.0\.0-SNAPSHOT\.war\s'

    if ($activePwa -ne $previousPwaWarExists) {
        throw "PWA deployment and staged backup state mismatch"
    }

    $requiredHosts = @(
        "edusecure-api-host",
        "edusecure-pwa-host"
    )

    if (-not $previousPwaWarExists) {
        $requiredHosts += "edusecure-host"
    }

    foreach ($virtualHost in $requiredHosts) {

        & $cli "--connect" `
            "--controller=127.0.0.1:$managementPort" `
            "--command=/subsystem=undertow/server=default-server/host=${virtualHost}:read-resource"

        if ($LASTEXITCODE -ne 0) {
            throw "Required virtual host missing: $virtualHost"
        }
    }

    Test-EduSecure -Port 8443


    function Assert-HostAlias {
        param(
            [string]$VirtualHost,
            [string]$ExpectedAlias
        )

        $result = & $cli "--connect" `
            "--controller=127.0.0.1:$managementPort" `
            "--command=/subsystem=undertow/server=default-server/host=${VirtualHost}:read-attribute(name=alias)"

        if ($LASTEXITCODE -ne 0) {
            throw "Cannot inspect alias: $VirtualHost"
        }

        $output = $result -join "`n"
        $pattern = '"result"\s*=>\s*\[\s*"' +
            [regex]::Escape($ExpectedAlias) +
            '"\s*\]'

        if ($output -notmatch $pattern) {
            throw "Unexpected alias configuration: $VirtualHost"
        }

        Write-Host "Alias verified: $VirtualHost"
    }

    Assert-HostAlias "edusecure-api-host" "api.edusecure.local"

    if ($previousPwaWarExists) {
        Assert-HostAlias "edusecure-pwa-host" "app.edusecure.local"
    }
    else {
        Assert-HostAlias "edusecure-host" "app.edusecure.local"
        Assert-HostAlias "edusecure-pwa-host" "candidate-pwa.edusecure.local"
    }


    function Assert-ActiveWarContent {
        param(
            [string]$DeploymentName,
            [string]$WarPath
        )

        $result = & $cli "--connect" `
            "--controller=127.0.0.1:$managementPort" `
            "--command=/deployment=${DeploymentName}:read-attribute(name=content)"

        if ($LASTEXITCODE -ne 0) {
            throw "Cannot inspect active deployment content"
        }

        $output = $result -join "`n"

        $match = [regex]::Match(
            $output,
            '(?s)"hash"\s*=>\s*bytes\s*\{([^}]+)\}'
        )

        if (-not $match.Success) {
            throw "Unable to identify managed deployment hash"
        }

        $bytes = [regex]::Matches(
            $match.Groups[1].Value,
            '0x([0-9a-fA-F]{2})'
        )

        if ($bytes.Count -ne 20) {
            throw "Invalid WildFly content hash"
        }

        $activeHash = (
            $bytes | ForEach-Object {
                $_.Groups[1].Value
            }
        ) -join ""

        $localHash = (
            Get-FileHash -LiteralPath $WarPath -Algorithm SHA1
        ).Hash

        if ($activeHash -ne $localHash) {
            throw "Active deployment does not match backup source: $DeploymentName"
        }

        Write-Host "Active WAR content verified: $DeploymentName"
    }

    Assert-ActiveWarContent `
        "edusecure-api-1.0.0-SNAPSHOT.war" `
        $stagedWar

    if ($previousPwaWarExists) {
        Assert-ActiveWarContent `
            "edusecure-pwa-1.0.0-SNAPSHOT.war" `
            $stagedPwaWar
    }

    Write-Host "WildFly deployment preflight passed"


    $deploymentStarted = $true


    # Stage the attested PWA WAR.
    Copy-Item -LiteralPath $pwaWar -Destination $stagedPwaWar -Force

    $stagedPwaHash = (Get-FileHash -LiteralPath $stagedPwaWar -Algorithm SHA256).Hash

    if ($stagedPwaHash -ne $pwaWarHash) {
        throw "PWA WAR integrity check failed after copying"
    }

    Write-Host "Copied PWA WAR integrity verified"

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


    # Deploy the PWA WAR to WildFly.
    $cliPwaPath = $stagedPwaWar.Replace('\', '/')

    & $cli "--connect" `
        "--controller=127.0.0.1:$managementPort" `
        "--command=deploy $cliPwaPath --force"

    if ($LASTEXITCODE -ne 0) {
        throw "PWA WAR deployment failed"
    }

    Write-Host "API and PWA WAR deployments completed"

    if (-not $previousPwaWarExists) {

        $hostMigrationAttempted = $true

        & $cli "--connect" `
            "--controller=127.0.0.1:$managementPort" `
            "--file=$migrationCli"

        if ($LASTEXITCODE -ne 0) {
            throw "PWA virtual host migration failed"
        }

        Write-Host "PWA virtual host migrated"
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


            # Restore the previous PWA WAR.
            if ($previousPwaWarExists) {
                Copy-Item -LiteralPath $backupPwaWar `
                    -Destination $stagedPwaWar -Force

                $restorePwaHash = (
                    Get-FileHash -LiteralPath $stagedPwaWar -Algorithm SHA256
                ).Hash

                if ($restorePwaHash -ne $backupPwaHash) {
                    throw "Restored PWA WAR integrity check failed"
                }

                $restorePwaPath = $stagedPwaWar.Replace('\', '/')

                & $cli "--connect" `
                    "--controller=127.0.0.1:$managementPort" `
                    "--command=deploy $restorePwaPath --force"

                if ($LASTEXITCODE -ne 0) {
                    throw "PWA WAR restoration failed"
                }

                Write-Host "Previous PWA WAR restored"
            }
            else {

                # Inspect deployment state before removing the new WAR.
                $deploymentInfo = & $cli "--connect" `
                    "--controller=127.0.0.1:$managementPort" `
                    "--command=deployment-info"

                if ($LASTEXITCODE -ne 0) {
                    throw "Unable to inspect WildFly deployments"
                }

                $pwaIsDeployed = (
                    ($deploymentInfo -join "`n") -match
                    '(?m)^\s*edusecure-pwa-1\.0\.0-SNAPSHOT\.war\s'
                )

                if ($pwaIsDeployed) {
                    & $cli "--connect" `
                        "--controller=127.0.0.1:$managementPort" `
                        "--command=undeploy edusecure-pwa-1.0.0-SNAPSHOT.war"

                    if ($LASTEXITCODE -ne 0) {
                        throw "PWA undeployment failed"
                    }

                    Write-Host "Candidate PWA WAR removed"
                }
                else {
                    Write-Host "No candidate PWA WAR to remove"
                }

                if (Test-Path -LiteralPath $stagedPwaWar) {
                    Remove-Item -LiteralPath $stagedPwaWar -Force
                }

                Write-Host "Legacy PWA restoration required"
            }


            if ($hostMigrationAttempted) {

                & $cli "--connect" `
                    "--controller=127.0.0.1:$managementPort" `
                    "--file=$rollbackHostCli"

                if ($LASTEXITCODE -ne 0) {
                    throw "Legacy virtual host restoration failed"
                }

                Write-Host "Legacy PWA virtual host restored"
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
