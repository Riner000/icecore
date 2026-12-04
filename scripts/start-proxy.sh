#!/usr/bin/env bash
# IceCore Proxy - script khởi động cho Termux / Linux
# Dùng:  ./start-proxy.sh [file.jar]      Biến tuỳ chọn: ICECORE_PROXY_HEAP (mặc định 512M), JAVA_BIN
set -u
JAR="${1:-icecore-proxy.jar}"
HEAP="${ICECORE_PROXY_HEAP:-512M}"
JAVA_BIN="${JAVA_BIN:-java}"
MIN_JAVA=25

[ -f "$JAR" ] || { echo "Không thấy file $JAR"; exit 1; }
command -v "$JAVA_BIN" >/dev/null 2>&1 || { echo "Không tìm thấy Java 25."; exit 1; }
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock

JVER="$("$JAVA_BIN" -version 2>&1 | grep -m1 ' version "' | sed -E 's/.*version "([0-9]+).*/\1/')"
JVER="${JVER:-0}"
echo "[IceCore Proxy] Java $JVER, heap $HEAP"
if [ "$JVER" -lt "$MIN_JAVA" ]; then
  echo "[IceCore Proxy] Cần Java $MIN_JAVA trở lên."
  exit 1
fi

exec "$JAVA_BIN" -Xms"$HEAP" -Xmx"$HEAP" -XX:+UseG1GC -XX:G1HeapRegionSize=4M \
  -XX:+ParallelRefProcEnabled -XX:+UnlockExperimentalVMOptions -XX:MaxInlineLevel=15 \
  -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -jar "$JAR"
