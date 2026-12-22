@echo off
cd /d "%~dp0"
where javac >nul 2>nul
if errorlevel 1 (
  echo Java was not found.
  echo Install JDK 17 or newer ^(for example from https://adoptium.net^),
  echo then run this file again.
  pause
  exit /b 1
)
echo Compiling the program ^(first run takes a few seconds^)...
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
dir /s /b src\main\java\*.java > build\sources.txt
javac -d build\classes @build\sources.txt
if errorlevel 1 (
  echo Compilation failed. Read the messages above.
  pause
  exit /b 1
)
java -cp build\classes com.group9.labseat.ui.swing.LabSeatGui
if errorlevel 1 pause
