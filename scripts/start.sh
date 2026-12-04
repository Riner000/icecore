#!/usr/bin/env bash
# IceCore - script khởi động cho Termux / Linux
# Dùng:  ./start.sh [file.jar]
# Biến tuỳ chọn:  ICECORE_HEAP (mặc định 5G)   JAVA_BIN (mặc định java)
#                 ICECORE_AUTORESTART=1 (tự chạy lại khi sập)   ICECORE_RESTART_DELAY (giây, mặc định 10)
#                 ICECORE_MIN_JAVA (mặc định 25: bản 26.x cần Java 25, bản 1.21.11 dùng 21)
set -u

JAR="${1:-icecore.jar}"
HEAP="${ICECORE_HEAP:-5G}"
JAVA_BIN="${JAVA_BIN:-java}"
MIN_JAVA="${ICECORE_MIN_JAVA:-25}"

if [ ! -f "$JAR" ]; then
  echo "Không thấy file $JAR"
  exit 1
fi
if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
  echo "Không tìm thấy Java. Trong Termux thử: pkg install openjdk-21"
  exit 1
fi

# Giữ CPU không ngủ khi tắt màn hình (chỉ có trong Termux, cần cài termux-api).
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock

JVER="$("$JAVA_BIN" -version 2>&1 | grep -m1 ' version "' | sed -E 's/.*version "([0-9]+).*/\1/')"
JVER="${JVER:-0}"
echo "[IceCore] Java $JVER, heap $HEAP"
if [ "$JVER" -lt "$MIN_JAVA" ]; then
  echo "[IceCore] Cần Java $MIN_JAVA trở lên (bản 26.x cần 25, bản 1.21.11 cần 21)."
  exit 1
fi

# Cảnh báo nếu heap lớn hơn RAM còn trống.
if [ -r /proc/meminfo ]; then
  AVAIL_MB="$(awk '/MemAvailable/ {print int($2/1024)}' /proc/meminfo)"
  case "$HEAP" in
    *G|*g) HEAP_MB=$(( ${HEAP%[Gg]} * 1024 )) ;;
    *M|*m) HEAP_MB=${HEAP%[Mm]} ;;
    *) HEAP_MB=0 ;;
  esac
  if [ -n "${AVAIL_MB:-}" ] && [ "$HEAP_MB" -gt 0 ] && [ "$AVAIL_MB" -lt $(( HEAP_MB + 1024 )) ]; then
    echo "[IceCore] Cảnh báo: RAM trống ${AVAIL_MB}MB, heap ${HEAP_MB}MB. Android có thể tự tắt tiến trình."
  fi
fi

# Bộ cờ G1 theo khuyến nghị phổ biến của cộng đồng Paper. Chỉnh sau khi đo bằng Spark.
FLAGS=(
  "-Xms${HEAP}" "-Xmx${HEAP}"
  -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=150
  -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem
  -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M
  -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4
  -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90
  -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:MaxTenuringThreshold=1
  -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8
)

# Tự khởi động lại khi server sập (bật bằng ICECORE_AUTORESTART=1). Thoát bình thường (mã 0, ví dụ lệnh stop)
# thì dừng hẳn. Sập 3 lần liên tiếp mà mỗi lần chạy chưa tới 60 giây thì bỏ cuộc để khỏi lặp vô hạn.
if [ "${ICECORE_AUTORESTART:-0}" != "1" ]; then
  exec "$JAVA_BIN" "${FLAGS[@]}" -jar "$JAR" --nogui
fi

DELAY="${ICECORE_RESTART_DELAY:-10}"
crashes=0
while true; do
  started=$(date +%s)
  "$JAVA_BIN" "${FLAGS[@]}" -jar "$JAR" --nogui
  code=$?
  if [ "$code" -eq 0 ]; then
    echo "[IceCore] Server đã tắt bình thường."
    break
  fi
  if [ $(( $(date +%s) - started )) -lt 60 ]; then crashes=$(( crashes + 1 )); else crashes=1; fi
  if [ "$crashes" -ge 3 ]; then
    echo "[IceCore] Sập 3 lần liên tiếp trong vòng 60 giây mỗi lần, dừng tự khởi động lại."
    break
  fi
  echo "[IceCore] Server thoát với mã $code, khởi động lại sau ${DELAY} giây (Ctrl+C để dừng)..."
  sleep "$DELAY"
done
