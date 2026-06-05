#!/bin/bash
cd "$(dirname "$0")"

LIBS=$(echo lib/*.jar 2>/dev/null | tr ' ' ':')
if [ -z "$LIBS" ]; then
    CP="build"
else
    CP="build:$LIBS"
fi

echo "Compiling..."
javac -d build $(find src -name "*.java")
if [ $? -ne 0 ]; then
    echo "Compilation failed."
    exit 1
fi
echo "Running..."
java -cp "$CP" mmproject.AudioCompressorApp
