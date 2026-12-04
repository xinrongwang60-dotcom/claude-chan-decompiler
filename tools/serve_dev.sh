#!/usr/bin/env bash
# v3.8.0 wxr 2026-12-04：启动本地后端桥接服务（开发调试用）
# 用法: bash tools/serve_dev.sh [端口]
set -u
PORT="${1:-17870}"
cd "$(dirname "$0")/.."
LOG="/tmp/cc_serve_${PORT}.log"
rm -f "$LOG"
java -jar dist/ClaudeChan.jar --serve --port="$PORT" > "$LOG" 2>&1 &
PID=$!
echo "pid=$PID port=$PORT log=$LOG"
# 等服务就绪
for i in $(seq 1 30); do
  sleep 1
  if grep -q "CC_API port=" "$LOG" 2>/dev/null; then
    cat "$LOG"
    exit 0
  fi
done
echo "启动超时"
cat "$LOG"
exit 1
