# 亮度偏移 —— 离线构建脚本
# 依赖：JDK 17、Android build-tools 34、Android platform 34（解压到本目录 .toolchain）
# 用法：pwsh -File build.ps1 [-Clean]

param([switch]$Clean)

$ErrorActionPreference = 'Stop'
$ROOT = Split-Path -Parent $MyInvocation.MyCommand.Path
$TC   = Join-Path $ROOT '.toolchain'
$JAVA_HOME = Join-Path $TC 'jdk-17.0.21.1+2'
$BT   = Join-Path $TC 'android-14'
$AJAR = Join-Path $TC 'android-34\android.jar'
$OUT  = Join-Path $ROOT 'build'
$KS   = Join-Path $ROOT 'keystore.jks'
$APK  = Join-Path $ROOT 'AutoBrightnessOffset.apk'

foreach ($p in @($JAVA_HOME, $BT, $AJAR)) {
    if (-not (Test-Path -LiteralPath $p)) { throw "缺少工具链：$p" }
}

$env:JAVA_HOME = $JAVA_HOME
$env:PATH = "$JAVA_HOME\bin;$env:PATH"

$JAVAC   = Join-Path $JAVA_HOME 'bin\javac.exe'
$JAREXE  = Join-Path $JAVA_HOME 'bin\jar.exe'
$KEYTOOL = Join-Path $JAVA_HOME 'bin\keytool.exe'
$AAPT2   = Join-Path $BT 'aapt2.exe'
$D8      = Join-Path $BT 'd8.bat'
$ZIPALIGN = Join-Path $BT 'zipalign.exe'
$APKSIGNER = Join-Path $BT 'apksigner.bat'

if ($Clean -and (Test-Path $OUT)) { Remove-Item $OUT -Recurse -Force }
foreach ($d in @('gen', 'classes', 'dex', 'res')) {
    $p = Join-Path $OUT $d
    if (Test-Path $p) { Remove-Item $p -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $p | Out-Null
}

Write-Host '[1/6] aapt2 compile'
& $AAPT2 compile --dir (Join-Path $ROOT 'res') -o (Join-Path $OUT 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile 失败' }

Write-Host '[2/6] aapt2 link'
& $AAPT2 link `
    -o (Join-Path $OUT 'base.apk') `
    -I $AJAR `
    --manifest (Join-Path $ROOT 'AndroidManifest.xml') `
    --java (Join-Path $OUT 'gen') `
    --min-sdk-version 26 `
    --target-sdk-version 34 `
    --version-code 3 `
    --version-name '1.2' `
    (Join-Path $OUT 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link 失败' }

Write-Host '[3/6] javac'
$srcs = @(Get-ChildItem (Join-Path $ROOT 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$gen  = @(Get-ChildItem (Join-Path $OUT 'gen') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& $JAVAC -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options `
    -classpath $AJAR -d (Join-Path $OUT 'classes') @srcs @gen
if ($LASTEXITCODE -ne 0) { throw 'javac 失败' }

Write-Host '[4/6] d8'
& $JAREXE cf (Join-Path $OUT 'classes.jar') -C (Join-Path $OUT 'classes') .
& $D8 --release --min-api 26 --lib $AJAR --output (Join-Path $OUT 'dex') (Join-Path $OUT 'classes.jar')
if ($LASTEXITCODE -ne 0) { throw 'd8 失败' }

Write-Host '[5/6] 打包 + zipalign'
$unsigned = Join-Path $OUT 'unsigned.apk'
Copy-Item (Join-Path $OUT 'base.apk') $unsigned -Force
& $JAREXE uf $unsigned -C (Join-Path $OUT 'dex') classes.dex
if ($LASTEXITCODE -ne 0) { throw 'jar 打包失败' }

$aligned = Join-Path $OUT 'aligned.apk'
& $ZIPALIGN -p -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw 'zipalign 失败' }

Write-Host '[6/6] 签名'
if (-not (Test-Path $KS)) {
    & $KEYTOOL -genkeypair -keystore $KS -storetype JKS -alias app `
        -keyalg RSA -keysize 2048 -validity 10950 `
        -storepass 'brightness' -keypass 'brightness' `
        -dname 'CN=AutoBrightness Offset, O=Local, C=CN'
    if ($LASTEXITCODE -ne 0) { throw 'keytool 失败' }
}

& $APKSIGNER sign --ks $KS --ks-key-alias app `
    --ks-pass 'pass:brightness' --key-pass 'pass:brightness' `
    --out $APK $aligned
if ($LASTEXITCODE -ne 0) { throw 'apksigner 失败' }

& $APKSIGNER verify --print-certs $APK
Write-Host ''
Write-Host ("APK: {0}  ({1:N2} MB)" -f $APK, ((Get-Item $APK).Length / 1MB))
