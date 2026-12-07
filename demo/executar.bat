@echo off
REM Compila e executa a demonstracao (requer apenas Java 17 ou superior).
cd /d "%~dp0"
chcp 65001 > nul
if exist out rmdir /s /q out
dir /s /b src\*.java > fontes.txt
javac -encoding UTF-8 --release 17 -d out @fontes.txt
if errorlevel 1 exit /b 1
del fontes.txt
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp out br.edu.unijui.integracao.Demonstracao %*
