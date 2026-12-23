@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0.."
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
if not exist dist mkdir dist
dir /s /b src\*.java > build\sources.txt
javac -encoding UTF-8 -d build\classes @build\sources.txt
if errorlevel 1 exit /b 1
jar cfm dist\BAI08-NHOM05.jar manifest.mf -C build\classes .
echo Da tao dist\BAI08-NHOM05.jar
