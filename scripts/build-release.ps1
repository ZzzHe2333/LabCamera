$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
if (!(Test-Path keystore.properties)) { throw "Create keystore.properties from the example first." }
& .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
if ($LASTEXITCODE -ne 0) { throw "Build failed" }
$apk = "app/build/outputs/apk/release/app-release.apk"
if (!(Test-Path $apk)) { throw "Signed APK missing; verify signing config." }
Get-Item $apk
