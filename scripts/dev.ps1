# 本地开发一键启动（Windows）
#
#   cd D:\WorkSpace\approval-agent
#   pwsh -File scripts\dev.ps1
#
# 前提：
#   1. 虚拟机上的 PostgreSQL 已按 scripts/create-dev-db.sh 建好 approval_dev 库
#   2. 虚拟机已放行内网 5432（见 deploy/README.md「本地开发直连」）
#
# dev 配置在 spring/src/main/resources/application-dev.yml，
# 不需要设置任何环境变量。

param(
    [int]$Port = 8080
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$spring = Join-Path $root 'spring'

$busy = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($busy) {
    Write-Error "端口 $Port 已被占用（pid=$($busy.OwningProcess)），先停掉旧进程"
}

Write-Host "[dev] 启动后端 (profile=dev, db=192.168.109.100:5432/approval_dev)"
Push-Location $spring
try {
    & mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
} finally {
    Pop-Location
}
