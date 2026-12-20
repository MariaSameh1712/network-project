@echo off
cd /d "%~dp0"
dir /s /b src\*.java | findstr /v "\\testing\\" > sources.txt
javac -d out @sources.txt
pause