# wxr 2026-12-04：用最小化干净环境启动 Electron，排除会话环境变量干扰
$exe = "D:\wxr-tools\decompiler-cn\web\release\win-unpacked\ClaudeChan.exe"
$out = "D:\wxr-tools\decompiler-cn\_electron_clean.txt"

# 关键：清除 ELECTRON_RUN_AS_NODE 与其他 ELECTRON_* 干扰
$env:ELECTRON_RUN_AS_NODE = $null
Remove-Item Env:ELECTRON_RUN_AS_NODE -ErrorAction SilentlyContinue
Remove-Item Env:ELECTRON_ENABLE_LOGGING -ErrorAction SilentlyContinue
Remove-Item Env:NODE_OPTIONS -ErrorAction SilentlyContinue

$lines = @()
$lines += "ELECTRON_RUN_AS_NODE after clear = [" + $env:ELECTRON_RUN_AS_NODE + "]"

$p = Start-Process -FilePath $exe -WorkingDirectory (Split-Path $exe) -PassThru
Start-Sleep -Seconds 12
$p.Refresh()
$lines += "PID=" + $p.Id
$lines += "HasExited=" + $p.HasExited
if ($p.HasExited) {
    $lines += "ExitCode=" + $p.ExitCode
} else {
    $lines += "ALIVE - Vue 版启动成功"
    $lines += "MainWindowTitle=" + $p.MainWindowTitle
}

# 列出相关进程
$lines += "=== processes ==="
Get-CimInstance Win32_Process | Where-Object { $_.Name -match 'ClaudeChan|java' } | ForEach-Object {
    $lines += "PID=$($_.ProcessId) $($_.Name) CMD=$($_.CommandLine)"
}

Set-Content -Path $out -Value ($lines -join "`n") -Encoding UTF8
