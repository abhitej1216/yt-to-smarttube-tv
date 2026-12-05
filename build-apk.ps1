$ErrorActionPreference = "Stop"

$Root = $PSScriptRoot
$Sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
$BuildTools = Join-Path $Sdk "build-tools\36.0.0"
$AndroidJar = Join-Path $Sdk "platforms\android-34\android.jar"

$JdkBin = "C:\Users\abhij\.jdks\jbr-21.0.11\bin"
$env:JAVA_HOME = "C:\Users\abhij\.jdks\jbr-21.0.11"
$env:PATH = "$JdkBin;$env:PATH"
$Javac = Join-Path $JdkBin "javac.exe"
$Jar = Join-Path $JdkBin "jar.exe"
$Keytool = Join-Path $JdkBin "keytool.exe"

$Aapt2 = Join-Path $BuildTools "aapt2.exe"
$D8 = Join-Path $BuildTools "d8.bat"
$Zipalign = Join-Path $BuildTools "zipalign.exe"
$Apksigner = Join-Path $BuildTools "apksigner.bat"

$BuildDir = Join-Path $Root "build"
$GenDir = Join-Path $BuildDir "gen"
$ClassesDir = Join-Path $BuildDir "classes"
$DexDir = Join-Path $BuildDir "dex"
$DistDir = Join-Path $Root "dist"

if (Test-Path $BuildDir) { Remove-Item -Recurse -Force $BuildDir }
New-Item -ItemType Directory -Force -Path $GenDir, $ClassesDir, $DexDir, $DistDir | Out-Null

$Keystore = Join-Path $Root "debug.keystore"
if (-not (Test-Path $Keystore)) {
    & $Keytool -genkeypair -v -keystore $Keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

Write-Host "1. Compiling resources with aapt2..."
$ResZip = Join-Path $BuildDir "res.zip"
& $Aapt2 compile --dir (Join-Path $Root "app\src\main\res") -o $ResZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "2. Linking resources and manifest..."
$UnsignedApk = Join-Path $BuildDir "app-unsigned.apk"
& $Aapt2 link `
    -o $UnsignedApk `
    -I $AndroidJar `
    --manifest (Join-Path $Root "app\src\main\AndroidManifest.xml") `
    --java $GenDir `
    --min-sdk-version 26 `
    --target-sdk-version 34 `
    --version-code 1 `
    --version-name "1.0" `
    $ResZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3. Compiling Java sources..."
$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path $GenDir -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }
$JavaFiles += Get-ChildItem -Path (Join-Path $Root "app\src\main\java") -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }

& $Javac --release 11 -encoding UTF-8 -classpath $AndroidJar -d $ClassesDir @JavaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "4. Converting classes to DEX with d8..."
$ClassFiles = Get-ChildItem -Path $ClassesDir -Filter "*.class" -Recurse | ForEach-Object { $_.FullName }
& $D8 --min-api 26 --lib $AndroidJar --output $DexDir @ClassFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "5. Packaging classes.dex into APK..."
& $Jar uf $UnsignedApk -C $DexDir "classes.dex"
if ($LASTEXITCODE -ne 0) { throw "jar uf failed" }

Write-Host "6. Aligning APK..."
$AlignedApk = Join-Path $BuildDir "app-aligned.apk"
& $Zipalign -f -p 4 $UnsignedApk $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "7. Signing APK..."
$FinalApk = Join-Path $DistDir "yt2smarttube-tv.apk"
& $Apksigner sign `
    --ks $Keystore `
    --ks-pass pass:android `
    --key-pass pass:android `
    --ks-key-alias androiddebugkey `
    --out $FinalApk `
    $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "8. Verifying APK signature..."
& $Apksigner verify --verbose $FinalApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Write-Host "SUCCESS! Built APK at: $FinalApk"
