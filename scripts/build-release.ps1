# Builds signed release APKs of Daymark and the Floating Companion.
# Asks for the keystore alias and passwords without echoing them and never saves them.
# Run from anywhere:  powershell -ExecutionPolicy Bypass -File scripts\build-release.ps1

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not (Test-Path (Join-Path $root 'daymark-release.jks'))) {
    Write-Host 'daymark-release.jks was not found in the repository root.' -ForegroundColor Red
    exit 1
}

function Read-Secret([string]$prompt) {
    $secure = Read-Host $prompt -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

$alias = Read-Host 'Key alias (press Enter for "daymark")'
if ([string]::IsNullOrWhiteSpace($alias)) { $alias = 'daymark' }
$storePassword = Read-Secret 'Keystore password'
$keyPassword = Read-Secret 'Key password (press Enter if it is the same)'
if ([string]::IsNullOrEmpty($keyPassword)) { $keyPassword = $storePassword }

if ([string]::IsNullOrEmpty($storePassword)) {
    Write-Host 'The keystore password was empty - not building.' -ForegroundColor Red
    exit 1
}

$env:KEY_ALIAS = $alias
$env:KEYSTORE_PASSWORD = $storePassword
$env:KEY_PASSWORD = $keyPassword
try {
    & .\gradlew.bat --stop | Out-Null
    & .\gradlew.bat --no-daemon :app:assembleRelease :floating-ai-companion:assembleRelease
    $code = $LASTEXITCODE
} finally {
    Remove-Item Env:KEYSTORE_PASSWORD, Env:KEY_PASSWORD, Env:KEY_ALIAS -ErrorAction SilentlyContinue
    $storePassword = $null; $keyPassword = $null
}

if ($code -eq 0) {
    Write-Host ''
    Write-Host 'Release APKs:' -ForegroundColor Green
    Write-Host "  $root\app\build\outputs\apk\release\app-release.apk"
    Write-Host "  $root\floating-ai-companion\build\outputs\apk\release\floating-ai-companion-release.apk"
} else {
    Write-Host "Build failed (exit code $code)." -ForegroundColor Red
}
exit $code
