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
rem Write every source path quoted, with forward slashes, so paths that
rem contain spaces (for example "C:\...\Lab seat\...") still compile.
setlocal EnableDelayedExpansion
(for /r "src\main\java" %%f in (*.java) do (
    set "p=%%f"
    echo "!p:\=/!"
)) > build\sources.txt
endlocal
javac -d build\classes @build\sources.txt
if errorlevel 1 (
  echo Compilation failed. Read the messages above.
  pause
  exit /b 1
)
java -cp build\classes com.group9.labseat.ui.swing.LabSeatGui
if errorlevel 1 pause
