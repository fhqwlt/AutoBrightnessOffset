# 首次使用前：拉取离线构建工具链
# 会在本目录生成 .toolchain（JDK 17 + build-tools 34 + platform 34，约 300MB）
# 之后执行 build.ps1 即可重新编译。

$ErrorActionPreference = 'Stop'
$ROOT = Split-Path -Parent $MyInvocation.MyCommand.Path
$TC = Join-Path $ROOT '.toolchain'
New-Item -ItemType Directory -Force -Path $TC | Out-Null

$items = @(
    @{ name = 'jdk.zip'; url = 'https://mirrors.tuna.tsinghua.edu.cn/Adoptium/17/jdk/x64/windows/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip' },
    @{ name = 'bt.zip';  url = 'https://dl.google.com/android/repository/build-tools_r34-windows.zip' },
    @{ name = 'pf.zip';  url = 'https://dl.google.com/android/repository/platform-34-ext7_r03.zip' }
)

foreach ($i in $items) {
    $f = Join-Path $TC $i.name
    if (-not (Test-Path $f)) {
        Write-Host "下载 $($i.name) ..."
        & curl.exe -sSL --retry 3 --retry-delay 2 -o $f $i.url
        if ($LASTEXITCODE -ne 0) { throw "下载失败：$($i.url)" }
    }
    Write-Host "解压 $($i.name)"
    tar.exe -xf $f -C $TC
    Remove-Item $f -Force
}

foreach ($d in @('jdk-17.0.21.1+2', 'android-14', 'android-34')) {
    if (-not (Test-Path (Join-Path $TC $d))) { throw "缺少 $d，解压异常" }
}
Write-Host '工具链就绪，可以执行 build.ps1'
