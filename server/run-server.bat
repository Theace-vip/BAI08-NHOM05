@echo off
chcp 65001 >nul
setlocal
set "ROOT=%~dp0.."
set "JAR=%ROOT%\dist\BAI08-NHOM05.jar"
if not exist "%JAR%" set "JAR=%ROOT%\release\BAI08-NHOM05.jar"
if exist "%JAR%" goto run
echo Chua co BAI08-NHOM05.jar (dist\ hoac release\).
echo Hay chay scripts\build-javac.bat (can JDK 11+) hoac mo du an trong NetBeans va chon Clean and Build.
pause
exit /b 1
:run
java -jar "%JAR%" ui server %*
