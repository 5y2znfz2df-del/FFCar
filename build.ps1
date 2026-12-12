# FFCar 的 APK 构建脚本（不用 Gradle，直接用 SDK 自带工具）
#
#   .\build.ps1            正常构建
#   .\build.ps1 -Run       构建完装到已连接的设备并启动
#
# 流程：aapt2 编译资源 -> aapt2 链接出基础 APK -> javac 编译 -> d8 转 dex
#       -> 把 dex 塞进 APK -> zipalign -> apksigner 签名
param([switch]$Run)

# 原生工具会往 stderr 打提示（比如 javac 的过时 API 警告），
# 用 Stop 会把那些当成异常，所以这里手动检查退出码
$ErrorActionPreference = 'Continue'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here

# ---------------------------------------------------------------- 环境 --
# d8（R8 8.2）对 JDK 21 编出来的 class 会崩，统一用 JDK 17
$Jdk17 = 'D:\jdk-17.0.14+7'
if (Test-Path "$Jdk17\bin\javac.exe") {
    $env:JAVA_HOME = $Jdk17
    $env:PATH = "$Jdk17\bin;" + $env:PATH
}

$Sdk = 'C:\Android\Sdk'
$Bt = Join-Path $Sdk 'build-tools\34.0.0'
$AndroidJar = Join-Path $Sdk 'platforms\android-34\android.jar'
$aapt2 = Join-Path $Bt 'aapt2.exe'
$d8 = Join-Path $Bt 'd8.bat'
$apksigner = Join-Path $Bt 'apksigner.bat'
$zipalign = Join-Path $Bt 'zipalign.exe'
$keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source

foreach ($t in @($aapt2, $d8, $apksigner, $zipalign, $AndroidJar)) {
    if (-not (Test-Path $t)) { throw "缺工具: $t" }
}
if (-not $keytool) { throw '找不到 keytool（JDK 没装？）' }

$src = Join-Path $here 'app\src\main'
$build = Join-Path $here 'build'
$gen = Join-Path $build 'gen'
$classes = Join-Path $build 'classes'
$dexOut = Join-Path $build 'dex'

foreach ($d in @($build, $gen, $classes, $dexOut)) {
    if (Test-Path $d) { Remove-Item $d -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}

# ------------------------------------------------------------ 1) 资源 --
Write-Host '[1/7] 编译资源…'
$resZip = Join-Path $build 'res.zip'
& $aapt2 compile --dir (Join-Path $src 'res') -o $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile 失败" }

Write-Host '[2/7] 链接资源 + 生成 R.java…'
$baseApk = Join-Path $build 'base.apk'
$linkArgs = @(
    'link', '-o', $baseApk,
    '-I', $AndroidJar,
    '--manifest', (Join-Path $src 'AndroidManifest.xml'),
    '-R', $resZip,
    '--java', $gen,
    '--min-sdk-version', '24',
    '--target-sdk-version', '34',
    '--auto-add-overlay'
)
& $aapt2 @linkArgs
if ($LASTEXITCODE -ne 0) { throw "aapt2 link 失败" }

# ------------------------------------------------------------- 2) 编译 --
Write-Host '[3/7] 编译 Java…'
$javaFiles = @()
$javaFiles += Get-ChildItem (Join-Path $src 'java') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$javaFiles += Get-ChildItem $gen -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
if ($javaFiles.Count -eq 0) { throw '没找到 .java 源文件' }

& javac -source 8 -target 8 -encoding UTF-8 -nowarn `
    -bootclasspath $AndroidJar `
    -d $classes @javaFiles 2>&1 | Out-File (Join-Path $build 'javac.log') -Encoding utf8
if ($LASTEXITCODE -ne 0) {
    Get-Content (Join-Path $build 'javac.log') | Select-Object -Last 40 | ForEach-Object { Write-Host "  $_" }
    throw "javac 失败"
}

# --------------------------------------------------------------- 3) dex --
Write-Host '[4/7] d8 转 dex…'
$classFiles = Get-ChildItem $classes -Recurse -Filter '*.class' | ForEach-Object { $_.FullName }
& $d8 --lib $AndroidJar --min-api 24 --output $dexOut @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }

# ------------------------------------------------------- 4) 塞进 APK --
Write-Host '[5/7] 打包…'
$unsigned = Join-Path $build 'unsigned.apk'
Copy-Item $baseApk $unsigned -Force
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsigned, 'Update')
try {
    $dexFile = Join-Path $dexOut 'classes.dex'
    if (-not (Test-Path $dexFile)) { throw "d8 没产出 classes.dex" }
    # 同名条目先删（重复构建时）
    $old = $zip.GetEntry('classes.dex')
    if ($old) { $old.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, $dexFile, 'classes.dex',
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {
    $zip.Dispose()
}

Write-Host '[6/7] 对齐 + 签名…'
$aligned = Join-Path $build 'aligned.apk'
if (Test-Path $aligned) { Remove-Item $aligned -Force }
& $zipalign -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

$ks = Join-Path $here 'tools\debug.jks'
if (-not (Test-Path $ks)) {
    Write-Host '  生成调试签名…'
    & $keytool -genkeypair -keystore $ks -alias androiddebugkey `
        -storepass android -keypass android -keyalg RSA -keysize 2048 `
        -validity 10000 -dname 'CN=Android Debug,O=Android,C=US' 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '生成签名失败' }
}

$final = Join-Path $here 'FFCar.apk'
if (Test-Path $final) { Remove-Item $final -Force }
& $apksigner sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --min-sdk-version 24 --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw 'apksigner 签名失败' }

Write-Host '[7/7] 校验…'
& $apksigner verify --min-sdk-version 24 $final
if ($LASTEXITCODE -ne 0) { throw '签名校验失败' }

$f = Get-Item $final
Write-Host ''
Write-Host ("APK: {0}" -f $f.FullName)
Write-Host ("大小: {0:N0} KB" -f ($f.Length / 1KB))
Write-Host ("SHA256: {0}" -f (Get-FileHash $final -Algorithm SHA256).Hash)

if ($Run) {
    $adb = Join-Path $Sdk 'platform-tools\adb.exe'
    & $adb install -r $final
    & $adb shell am start -n com.ffcar/.MainActivity
}
