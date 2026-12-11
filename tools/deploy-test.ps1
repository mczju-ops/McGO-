# 构建 + 部署到测试服（一条命令）
#
# 用法：
#   .\tools\deploy-test.ps1              # 只部署 target 里已有的 jar
#   .\tools\deploy-test.ps1 -Build       # 先 mvn package，再部署
#
# 约定（2026-12-11 用户要求）：**每次构建后都要部署到测试服**。
# 部署只做三件事：备份旧 jar → 复制新 jar → 校验哈希；不重启服务器、不动插件数据。

param(
    [string]$ServerDir = 'E:\MCpaper',
    [string]$JarName = 'McGO-1.1.jar',
    [string]$RepoRoot = (Resolve-Path "$PSScriptRoot\..").Path,
    [string]$JavaHome = 'E:\MCpaper\_jdk25',
    [string]$MavenRepo = 'E:\Intellij_Idea\plugins\.m2repo',
    [switch]$Build
)

$ErrorActionPreference = 'Stop'

$jar = Join-Path $RepoRoot "target\$JarName"
$plugins = Join-Path $ServerDir 'plugins'
$target = Join-Path $plugins $JarName
$backupDir = Join-Path $ServerDir '_jar-backup'

if ($Build) {
    $mvn = 'E:\Intellij_Idea\IntelliJ IDEA 2025.3.2\plugins\maven\lib\maven3\bin\mvn.cmd'
    if (-not (Test-Path $mvn)) { throw "找不到 Maven：$mvn" }
    $env:JAVA_HOME = $JavaHome
    Write-Host "[build] mvn package ..." -ForegroundColor Cyan
    & $mvn -o -q -DskipTests "-Dmaven.repo.local=$MavenRepo" package
    if ($LASTEXITCODE -ne 0) { throw "构建失败（exit $LASTEXITCODE）" }
}

if (-not (Test-Path $jar)) { throw "没有找到构建产物：$jar（先跑 -Build 或手动 mvn package）" }
if (-not (Test-Path $plugins)) { throw "找不到测试服插件目录：$plugins" }

# 服务器在跑时 Windows 会锁住已加载的 jar，复制会失败；先提示而不是硬拷。
$running = Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -and $_.CommandLine -match 'paper.*\.jar' }
if ($running) {
    Write-Warning "检测到 Paper 可能在运行（PID $($running.ProcessId -join ',')）。jar 可能被锁，复制失败请先停服。"
}

New-Item -ItemType Directory -Force $backupDir | Out-Null
if (Test-Path $target) {
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $backup = Join-Path $backupDir "$([IO.Path]::GetFileNameWithoutExtension($JarName))-$stamp.jar"
    Copy-Item $target $backup -Force
    Write-Host "[backup] $backup" -ForegroundColor DarkGray
}

Copy-Item $jar $target -Force

$srcHash = (Get-FileHash $jar -Algorithm SHA256).Hash
$dstHash = (Get-FileHash $target -Algorithm SHA256).Hash
if ($srcHash -ne $dstHash) { throw "部署后哈希不一致：$srcHash != $dstHash" }

$size = (Get-Item $target).Length
Write-Host "[deploy] $target  ($size bytes, sha256 $($srcHash.Substring(0,12))…)" -ForegroundColor Green

# 版本改了文件名会变：把同目录其它 McGO-*.jar 清掉，避免服务器一次加载两个同名插件。
Get-ChildItem $plugins -Filter 'McGO-*.jar' | Where-Object { $_.Name -ne $JarName } | ForEach-Object {
    try {
        Remove-Item $_.FullName -Force
        Write-Host "[clean] 移除旧版本 $($_.Name)" -ForegroundColor DarkGray
    } catch {
        Write-Warning "旧版本 $($_.Name) 删除失败（服务器可能在运行），请停服后手动删除，否则会重复加载插件。"
    }
}
Write-Host "下次启动/重启服务器生效；插件数据（weapons.yml 等）按 data-version 自动备份并覆盖。" -ForegroundColor DarkGray

