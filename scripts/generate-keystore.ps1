$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
New-Item -ItemType Directory -Force signing | Out-Null
if (Test-Path signing/labcamera.jks) { throw "Signing key already exists; refusing to overwrite." }
keytool -genkeypair -v -keystore signing/labcamera.jks -storetype JKS -alias labcamera -keyalg RSA -keysize 2048 -validity 18250
if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
Write-Host "Copy keystore.properties.example to keystore.properties and enter your local passwords."
