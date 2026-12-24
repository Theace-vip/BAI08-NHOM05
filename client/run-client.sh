#!/usr/bin/env bash
# Bật giao diện Client (Máy nhận) trên Linux/macOS.
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAR="$ROOT/dist/BAI08-NHOM05.jar"
if [ ! -f "$JAR" ]; then
  echo "Chua co $JAR. Hay build truoc (NetBeans Clean and Build hoac scripts/build-javac.sh)."
  exit 1
fi
exec java -jar "$JAR" ui client "$@"
