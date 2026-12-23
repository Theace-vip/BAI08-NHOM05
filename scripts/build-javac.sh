#!/usr/bin/env bash
# Build dự án bằng javac (dùng khi không có NetBeans/Ant).
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
rm -rf build/classes
mkdir -p build/classes dist
find src -name '*.java' > build/sources.txt
javac -encoding UTF-8 -d build/classes @build/sources.txt
jar cfm dist/BAI08-NHOM05.jar manifest.mf -C build/classes .
echo "Da tao dist/BAI08-NHOM05.jar"
