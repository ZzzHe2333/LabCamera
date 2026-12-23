# Run locally on Windows with JDK 17 and GitHub CLI installed.
# Creates an owner-controlled key, uploads only to encrypted repository Secrets.
# Never prints the private key or password.
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
$repo = "ZzzHe2333/LabCamera"
Get-Command gh, keytool -ErrorAction Stop | Out-Null
gh auth status
if ($LASTEXITCODE -ne 0) { throw "Sign in with gh auth login first." }
$remote = gh secret list --repo $repo --json name
if ($LASTEXITCODE -ne 0) { throw "Cannot read repository secret names." }
$names = ($remote | ConvertFrom-Json).name
if ($names -contains "LABCAMERA_KEYSTORE_B64" -or $names -contains "LABCAMERA_KEYSTORE_PASSWORD") {
    throw "Release secrets already exist. Refusing to replace a potentially established signing identity."
}
New-Item -ItemType Directory -Force signing | Out-Null
$ks = Join-Path (Get-Location) "signing/labcamera.jks"
$config = Join-Path (Get-Location) "keystore.properties"
if ((Test-Path $ks) -or (Test-Path $config)) { throw "Local signing files already exist; refusing to overwrite." }
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$pass = [Convert]::ToBase64String($bytes)
$env:LABCAMERA_LOCAL_SIGNING_PASSWORD = $pass
try {
    keytool -genkeypair -keystore $ks -storetype JKS -alias labcamera -keyalg RSA -keysize 3072 -validity 18250 -dname "CN=LabCamera Release" -storepass:env LABCAMERA_LOCAL_SIGNING_PASSWORD -keypass:env LABCAMERA_LOCAL_SIGNING_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw "keytool failed." }
    @("storeFile=signing/labcamera.jks","storePassword=$pass","keyAlias=labcamera","keyPassword=$pass") | Set-Content -Path $config -Encoding ASCII
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($ks)) | gh secret set LABCAMERA_KEYSTORE_B64 --repo $repo
    if ($LASTEXITCODE -ne 0) { throw "Keystore upload failed. Local key is retained; do not regenerate it." }
    $pass | gh secret set LABCAMERA_KEYSTORE_PASSWORD --repo $repo
    if ($LASTEXITCODE -ne 0) { throw "Password upload failed. Local key is retained; do not regenerate it." }
    Write-Host "Secrets configured. Back up signing/labcamera.jks and keystore.properties privately."
} finally {
    Remove-Item Env:LABCAMERA_LOCAL_SIGNING_PASSWORD -ErrorAction SilentlyContinue
    $pass = $null
    [Array]::Clear($bytes, 0, $bytes.Length)
}
