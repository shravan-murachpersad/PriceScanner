#!/bin/sh
# Builds MeteoFranceCycloneGui.jar (executable). Requires a JDK 17+.
set -e
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/classes
javac --release 17 -encoding UTF-8 -d build/classes MeteoFranceCycloneGui.java
jar --create --file MeteoFranceCycloneGui.jar --main-class MeteoFranceCycloneGui -C build/classes .
rm -rf build
echo "Built MeteoFranceCycloneGui.jar - run it with: java -jar MeteoFranceCycloneGui.jar"
