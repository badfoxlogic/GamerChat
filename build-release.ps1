param()

$ErrorActionPreference = "Stop"
$keystorePath = "D:\ANDROID\KEYSTORE\badfoxlogic.jks"

if (-not (Test-Path $keystorePath -PathType Leaf)) {
    throw "Keystore not found: $keystorePath"
}

$storePasswordSecure = Read-Host "Enter badfoxlogic.jks keystore password" -AsSecureString
$keyPasswordSecure = Read-Host "Enter badfoxlogic key password" -AsSecureString

if ($storePasswordSecure.Length -lt 6 -or $keyPasswordSecure.Length -lt 6) {
    throw "Keystore and key passwords must contain at least 6 characters."
}

$storePasswordPointer = [IntPtr]::Zero
$keyPasswordPointer = [IntPtr]::Zero

try {
    $storePasswordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($storePasswordSecure)
    $keyPasswordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($keyPasswordSecure)

    $env:BADFOX_RELEASE_STORE_FILE = $keystorePath
    $env:BADFOX_RELEASE_STORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($storePasswordPointer)
    $env:BADFOX_RELEASE_KEY_ALIAS = "badfoxlogic"
    $env:BADFOX_RELEASE_KEY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPasswordPointer)
    $env:ANDROID_HOME = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "C:\Android\Sdk" }
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

    & "$PSScriptRoot\gradlew.bat" :app:assembleRelease
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }

    $apkPath = Join-Path $PSScriptRoot "app\build\outputs\apk\release\app-release.apk"
    if (-not (Test-Path $apkPath -PathType Leaf)) {
        throw "Release APK not found: $apkPath"
    }

    $apksigner = Get-ChildItem (Join-Path $env:ANDROID_HOME "build-tools") -Filter apksigner.bat -Recurse |
        Sort-Object FullName |
        Select-Object -Last 1

    if ($null -eq $apksigner) {
        throw "apksigner.bat was not found in Android SDK build-tools."
    }

    & $apksigner.FullName verify --verbose --print-certs $apkPath
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }

    Get-FileHash $apkPath -Algorithm SHA256
    Write-Host "Signed release APK: $apkPath" -ForegroundColor Green
}
finally {
    if ($storePasswordPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($storePasswordPointer)
    }

    if ($keyPasswordPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPasswordPointer)
    }

    Remove-Item Env:BADFOX_RELEASE_STORE_FILE -ErrorAction SilentlyContinue
    Remove-Item Env:BADFOX_RELEASE_STORE_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:BADFOX_RELEASE_KEY_ALIAS -ErrorAction SilentlyContinue
    Remove-Item Env:BADFOX_RELEASE_KEY_PASSWORD -ErrorAction SilentlyContinue
    & "$PSScriptRoot\gradlew.bat" --stop | Out-Null
}

