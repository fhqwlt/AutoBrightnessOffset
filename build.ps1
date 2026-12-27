# 亮度偏移 —— 离线构建脚本
# 依赖：JDK 17、Android build-tools 34、Android platform 34（解压到本目录 .toolchain）
# 用法：pwsh -File build.ps1 [-Clean]

param([switch]$Clean)

$ErrorActionPreference = 'Stop'
$ROOT = Split-Path -Parent $MyInvocation.MyCommand.Path

# aapt2 不认非 ASCII 路径：工程父目录带中文时，镜像到纯 ASCII 临时目录构建，再拷回产物
if ($ROOT -match '[^\x00-\x7F]') {
    $mirror = Join-Path $env:TEMP 'appoffset-build'
    if (Test-Path -LiteralPath $mirror) { Remove-Item -LiteralPath $mirror -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $mirror | Out-Null
    foreach ($d in @('res', 'src', 'assets')) {
        $s = Join-Path $ROOT $d
        if (Test-Path -LiteralPath $s) { Copy-Item -LiteralPath $s -Destination (Join-Path $mirror $d) -Recurse -Force }
    }
    Copy-Item -LiteralPath (Join-Path $ROOT 'AndroidManifest.xml') -Destination $mirror -Force
    Copy-Item -LiteralPath (Join-Path $ROOT 'build.ps1') -Destination $mirror -Force
    $signKs = Join-Path (Split-Path -Parent $ROOT) '签名\keystore.jks'
    if (Test-Path -LiteralPath $signKs) {
        Copy-Item -LiteralPath $signKs -Destination (Join-Path $mirror 'keystore.jks') -Force
    } elseif (Test-Path -LiteralPath (Join-Path $ROOT 'keystore.jks')) {
        Copy-Item -LiteralPath (Join-Path $ROOT 'keystore.jks') -Destination $mirror -Force
    }
    & pwsh -NoProfile -File (Join-Path $mirror 'build.ps1') -Clean
    if ($LASTEXITCODE -ne 0) { throw '镜像目录构建失败' }
    Copy-Item -LiteralPath (Join-Path $mirror 'AutoBrightnessOffset.apk') -Destination (Join-Path $ROOT 'AutoBrightnessOffset.apk') -Force
    Write-Host ("APK: {0}  ({1:N2} MB)" -f (Join-Path $ROOT 'AutoBrightnessOffset.apk'),
        ((Get-Item -LiteralPath (Join-Path $ROOT 'AutoBrightnessOffset.apk')).Length / 1MB))
    exit 0
}

$TC   = Join-Path $ROOT '.toolchain'
$JAVA_HOME = Join-Path $TC 'jdk-17.0.21.1+2'
$BT   = Join-Path $TC 'android-14'
$AJAR = Join-Path $TC 'android-34\android.jar'
# 本机已有的一套工具链（简繁转换用过的），.toolchain 缺失时直接复用，不重复安装
if (-not (Test-Path -LiteralPath $JAVA_HOME)) { $JAVA_HOME = 'Z:\Android\jdk\jdk-17.0.21.1+2' }
if (-not (Test-Path -LiteralPath $BT))       { $BT = 'Z:\Android\sdkraw\buildtools\android-14' }
if (-not (Test-Path -LiteralPath $AJAR))     { $AJAR = 'Z:\Android\sdkraw\platform\android-34-ext12\android.jar' }
$ASSETS = Join-Path $ROOT 'assets'
$OUT  = Join-Path $ROOT 'build'
$KS   = Join-Path (Split-Path -Parent $ROOT) '签名\keystore.jks'
if (-not (Test-Path -LiteralPath $KS)) { $KS = Join-Path $ROOT 'keystore.jks' }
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
    --version-code 5 `
    --version-name '1.4' `
    -A $ASSETS `
    (Join-Path $OUT 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link 失败' }

# aapt2 在 Windows 下会把 assets 条目名写成反斜杠（assets\reward\x.png），安卓端按 / 找不到，重写一遍
Add-Type -AssemblyName System.IO.Compression.FileSystem
$baseApk = Join-Path $OUT 'base.apk'
$normApk = Join-Path $OUT 'base_norm.apk'
$zi = [System.IO.Compression.ZipFile]::OpenRead($baseApk)
$zo = [System.IO.Compression.ZipFile]::Open($normApk, [System.IO.Compression.ZipArchiveMode]::Create)
foreach ($e in $zi.Entries) {
    $name = $e.FullName.Replace('\', '/')
    $ne = $zo.CreateEntry($name, [System.IO.Compression.CompressionLevel]::NoCompression)
    $ne.LastWriteTime = $e.LastWriteTime
    $s = $e.Open(); $d = $ne.Open(); $s.CopyTo($d); $d.Close(); $s.Close()
}
$zi.Dispose(); $zo.Dispose()
Remove-Item -LiteralPath $baseApk -Force
Move-Item -LiteralPath $normApk -Destination $baseApk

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

