$ErrorActionPreference = 'Stop'
$repo = 'SkyCom-s-r-o/skycom-lab'
$dir = Join-Path $HOME '.skycom-signing'
$key = Join-Path $dir 'road-vision.p12'
$null = Get-Command keytool -ErrorAction Stop
$null = Get-Command gh -ErrorAction Stop
gh auth status
if ($LASTEXITCODE -ne 0) { throw 'Run gh auth login first.' }
$existingJson = gh variable list --repo $repo --json name,value
if ($LASTEXITCODE -ne 0) { throw 'Cannot read repository variables.' }
$pinned = ($existingJson | ConvertFrom-Json | Where-Object { $_.name -eq 'ROAD_VISION_CERT_SHA256' } | Select-Object -First 1).value
if ($pinned -and -not (Test-Path $key)) { throw "Signing certificate already pinned. Restore original key at $key; do not generate a replacement." }
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$secure = Read-Host 'Enter a strong keystore password (save it securely)' -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $env:RV_KEY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    if ($env:RV_KEY_PASSWORD.Length -lt 12) { throw 'Use at least 12 characters.' }
    if (-not (Test-Path $key)) {
        & keytool -genkeypair -storetype PKCS12 -keystore $key -alias roadvision -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=SKYCOM Road Vision,O=SkyCom' -storepass:env RV_KEY_PASSWORD -keypass:env RV_KEY_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
    }
    $cert = Join-Path $dir 'road-vision-public.der'
    & keytool -exportcert -storetype PKCS12 -keystore $key -alias roadvision -storepass:env RV_KEY_PASSWORD -file $cert
    if ($LASTEXITCODE -ne 0) { throw 'Certificate export failed.' }
    $sha = (Get-FileHash -Algorithm SHA256 $cert).Hash.ToLowerInvariant()
    if ($pinned -and $pinned.ToLowerInvariant() -ne $sha) { throw 'Certificate differs from pinned certificate. Restore the original key.' }
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($key)) | gh secret set ROAD_VISION_KEYSTORE_BASE64 --repo $repo
    if ($LASTEXITCODE -ne 0) { throw 'Keystore secret upload failed.' }
    $env:RV_KEY_PASSWORD | gh secret set ROAD_VISION_KEYSTORE_PASSWORD --repo $repo
    if ($LASTEXITCODE -ne 0) { throw 'Password secret upload failed.' }
    gh variable set ROAD_VISION_CERT_SHA256 --body $sha --repo $repo
    if ($LASTEXITCODE -ne 0) { throw 'Fingerprint variable upload failed.' }
    Write-Host "Signing configured. Certificate SHA-256: $sha"
    Write-Host "Back up $key and its password securely. Never commit the keystore."
    Write-Host 'Run: gh workflow run road-vision-android.yml --repo SkyCom-s-r-o/skycom-lab --ref main'
} finally {
    Remove-Item Env:RV_KEY_PASSWORD -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
}
