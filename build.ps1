# FFCar build script - no Gradle. Uses Android SDK aapt2 / javac / d8 / zipalign / apksigner.
# Usage: powershell -ExecutionPolicy Bypass -File build.ps1
$ErrorActionPreference = 'Stop'

$Root   = $PSScriptRoot
$App    = Join-Path $Root 'app\src\main'
$Sdk    = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { 'C:\Android\Sdk' }
$Bt     = Join-Path $Sdk 'build-tools\34.0.0'
$Jar    = Join-Path $Sdk 'platforms\android-34\android.jar'
$Out    = Join-Path $Root 'build'
$ApkOut = Join-Path $Root 'out'

$VersionCode = '4'
$VersionName = '1.2.0'
$MinSdk      = '24'
$TargetSdk   = '34'

foreach ($p in @($Bt, $Jar)) {
    if (-not (Test-Path $p)) { throw "Missing $p (install Android SDK 34 + build-tools 34.0.0)" }
}

if (Test-Path $Out) { Remove-Item $Out -Recurse -Force }
New-Item -ItemType Directory -Force -Path $Out, "$Out\gen", "$Out\classes", "$Out\dex", $ApkOut | Out-Null

Write-Host '==> aapt2 compile' -ForegroundColor Cyan
& "$Bt\aapt2.exe" compile --dir "$App\res" -o "$Out\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '==> aapt2 link' -ForegroundColor Cyan
& "$Bt\aapt2.exe" link -o "$Out\base.apk" -I $Jar --manifest "$App\AndroidManifest.xml" --java "$Out\gen" --min-sdk-version $MinSdk --target-sdk-version $TargetSdk --version-code $VersionCode --version-name $VersionName "$Out\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '==> javac' -ForegroundColor Cyan
$sources = @()
$sources += Get-ChildItem -Path "$App\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$sources += Get-ChildItem -Path "$Out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& javac -encoding UTF-8 -source 8 -target 8 -nowarn -classpath $Jar -d "$Out\classes" @sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '==> d8' -ForegroundColor Cyan
$classes = Get-ChildItem -Path "$Out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$Bt\d8.bat" --release --lib $Jar --min-api $MinSdk --output "$Out\dex" @classes
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '==> add classes.dex' -ForegroundColor Cyan
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression
$dexBytes = [IO.File]::ReadAllBytes("$Out\dex\classes.dex")
$zip = [IO.Compression.ZipFile]::Open("$Out\base.apk", [IO.Compression.ZipArchiveMode]::Update)
try {
    $existing = $zip.GetEntry('classes.dex')
    if ($existing) { $existing.Delete() }
    $entry = $zip.CreateEntry('classes.dex', [IO.Compression.CompressionLevel]::Optimal)
    $s = $entry.Open()
    try { $s.Write($dexBytes, 0, $dexBytes.Length) } finally { $s.Dispose() }
} finally { $zip.Dispose() }

Write-Host '==> zipalign' -ForegroundColor Cyan
& "$Bt\zipalign.exe" -f 4 "$Out\base.apk" "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

$ks = Join-Path $Root 'signing\ffcar.jks'
if (-not (Test-Path $ks)) {
    Write-Host '==> generate signing key' -ForegroundColor Cyan
    New-Item -ItemType Directory -Force -Path (Split-Path $ks) | Out-Null
    & keytool -genkeypair -keystore $ks -alias ffcar -keyalg RSA -keysize 2048 -validity 10000 -storepass ffcar2024 -keypass ffcar2024 -dname "CN=FFCar, OU=FFCar, O=FFCar, C=CN"
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}

Write-Host '==> apksigner' -ForegroundColor Cyan
$final = Join-Path $ApkOut "FFCar-$VersionName.apk"
& "$Bt\apksigner.bat" sign --ks $ks --ks-pass pass:ffcar2024 --key-pass pass:ffcar2024 --ks-key-alias ffcar --out $final "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

& "$Bt\apksigner.bat" verify --print-certs $final
$size = [math]::Round((Get-Item $final).Length / 1MB, 2)
Write-Host "==> done: $final ($size MB)" -ForegroundColor Green
