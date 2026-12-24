@echo off
chcp 65001 >nul
setlocal
set "ROOT=%~dp0.."
if not exist "%ROOT%\dist\BAI08-NHOM05.jar" (
  echo Chua co dist\BAI08-NHOM05.jar.
  echo Hay mo du an trong NetBeans va chon Clean and Build, hoac chay scripts\build-javac.bat
  pause
  exit /b 1
)
java -jar "%ROOT%\dist\BAI08-NHOM05.jar" ui server %*
