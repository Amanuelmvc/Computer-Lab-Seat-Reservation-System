#!/bin/sh
# Double-click launcher for macOS (rename or copy to .command works too).
cd "$(dirname "$0")" || exit 1
if ! command -v javac >/dev/null 2>&1; then
    echo "Java was not found."
    echo "Install JDK 17 or newer (for example from https://adoptium.net),"
    echo "then run this file again."
    exit 1
fi
echo "Compiling the program (first run takes a few seconds)..."
javac -d out *.java || { echo "Compilation failed. Read the messages above."; exit 1; }
exec java -cp out LabSeatGui
