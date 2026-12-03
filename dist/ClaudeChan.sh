#!/usr/bin/env bash
# Claude 大小姐反编译工坊 — mac/linux 启动脚本
# 用法: ./ClaudeChan.sh            # 打开 GUI
#       ./ClaudeChan.sh --decompile app.jar -o out   # 命令行
DIR="$(cd "$(dirname "$0")" && pwd)"
JAVA_BIN="java"
if [ -n "$CLAUDECHAN_JAVA" ] && [ -x "$CLAUDECHAN_JAVA" ]; then
  JAVA_BIN="$CLAUDECHAN_JAVA"
elif [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
fi
exec "$JAVA_BIN" -Dfile.encoding=UTF-8 -jar "$DIR/ClaudeChan.jar" "$@"
