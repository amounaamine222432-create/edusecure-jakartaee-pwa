
$ErrorActionPreference = "Stop"

# Project root
$root = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..")).Path

# Load DEV configuration
$configFile = Join-Path $root "deployment\wildfly\dev\edusecure-dev.properties"

if (-not (Test-Path $configFile)) {
    throw "DEV configuration not found"
}

$config = @{}

Get-Content $configFile | ForEach-Object {
    $line = $_.Trim().TrimStart([char]0xFEFF)

    if ($line -match '^([^#=\s]+)\s*=(.*)$') {
        $config[$matches[1]] = $matches[2].Trim()
    }
}

# WildFly settings
$wildfly = "C:\wildfly-42.0.0.Final"
$hostAddress = $config["wildfly.host"]
$managementPort = $config["wildfly.management.port"]
$httpPort = $config["wildfly.http.port"]

# Application settings
$apiHost = $config["api.aliases"]
$pwaHost = $config["host.aliases"]
$pwaTarget = $config["host.path"]

# DEV safeguards
if ($hostAddress -ne "127.0.0.1") {
    throw "DEV deployment must remain local"
}

if ($apiHost -ne "api.edusecure.local" -or
    $pwaHost -ne "app.edusecure.local") {
    throw "Unexpected DEV domains"
}

if ($config["api.context"] -ne "/") {
    throw "Invalid API context"
}

if ($pwaTarget -replace '\\','/' -ne "C:/edusecure/pwa") {
    throw "Unexpected DEV PWA path"
}

if ($managementPort -notmatch '^\d+$' -or
    $httpPort -notmatch '^\d+$') {
    throw "Invalid ports"
}

$pwaSource = Join-Path $root "frontend\pwa"

$war = Join-Path $root "backend\edusecure-api\target\edusecure-api-1.0.0-SNAPSHOT.war"

Write-Host "[1/4] Compilation Maven et tests"

& mvn -f (Join-Path $root "backend\pom.xml") -pl edusecure-api -am clean verify

if ($LASTEXITCODE -ne 0) {
    throw "Maven build failed"
}

Write-Host "[2/4] Deploying PWA"

if (-not (Test-Path $pwaSource)) {
    throw "PWA directory not found"
}

New-Item -ItemType Directory -Force $pwaTarget | Out-Null

Copy-Item -Path (Join-Path $pwaSource "*") -Destination $pwaTarget -Recurse -Force

Write-Host "[3/4] Deploying WildFly API"

if (-not (Test-Path $war)) {
    throw "WAR not found"
}

Push-Location $root

try {
    & (Join-Path $wildfly "bin\jboss-cli.bat") "--connect" "--controller=$($hostAddress):$managementPort" "--command=deploy backend/edusecure-api/target/edusecure-api-1.0.0-SNAPSHOT.war --force"

    if ($LASTEXITCODE -ne 0) {
        throw "WildFly deployment failed"
    }
}
finally {
    Pop-Location
}

Write-Host "[4/4] HTTP tests"

$apiUrl = "http://$($apiHost):$httpPort/api/health"
$pwaUrl = "http://$($pwaHost):$httpPort/"

& curl.exe --silent --show-error --fail --noproxy "*" $apiUrl

if ($LASTEXITCODE -ne 0) {
    throw "API is unavailable"
}

& curl.exe --silent --show-error --fail --noproxy "*" -o NUL $pwaUrl

if ($LASTEXITCODE -ne 0) {
    throw "PWA is unavailable"
}

Write-Host ""
Write-Host "DEV DEPLOYMENT SUCCEEDED"
