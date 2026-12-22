#!/bin/sh
# Launcher for the desktop program on macOS and Linux.
# (The run-desktop.command copy is the file macOS opens on double-click.)
cd "$(dirname "$0")" || exit 1
if ! command -v javac >/dev/null 2>&1; then
    echo "Java was not found."
    echo "Install JDK 17 or newer (for example from https://adoptium.net),"
    echo "then run this file again."
    exit 1
fi
echo "Compiling the program (first run takes a few seconds)..."
rm -rf build/classes
mkdir -p build/classes
find src/main/java -name '*.java' > build/sources.txt
javac -d build/classes @build/sources.txt || { echo "Compilation failed. Read the messages above."; exit 1; }
exec java -cp build/classes com.group9.labseat.ui.swing.LabSeatGui
