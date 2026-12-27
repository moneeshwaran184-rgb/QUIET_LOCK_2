$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$bt="$HOME/AppData/Local/Android/Sdk/build-tools/35.0.0"
$apk="deliverables/QuietLock-release.apk"
$secret=Get-Content .release-private/password.dpapi | ConvertTo-SecureString
try {
 $env:QL_PASS=[Net.NetworkCredential]::new("",$secret).Password
 & "$bt/apksigner.bat" sign --ks .release-private/quietlock.jks --ks-key-alias quietlock --ks-pass env:QL_PASS --out $apk app/build/outputs/apk/release/app-release-unsigned.apk
 if($LASTEXITCODE){throw "Signing failed"}
} finally { Remove-Item Env:QL_PASS -ErrorAction SilentlyContinue }
& "$bt/apksigner.bat" verify --verbose --print-certs $apk
if($LASTEXITCODE){throw "Verification failed"}
& "$bt/aapt.exe" dump permissions $apk
