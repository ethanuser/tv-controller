#!/bin/bash
# Renders the built-in day and night sounds to WAV on this Mac: ./preview.sh [seconds]
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build/preview/classes
javac -nowarn -d build/preview/classes app/src/com/tvcontroller/ambient/{Source,Ocean,Birds}.java tools/Preview.java
java -cp build/preview/classes com.tvcontroller.ambient.Preview build/preview "${1:-60}"
