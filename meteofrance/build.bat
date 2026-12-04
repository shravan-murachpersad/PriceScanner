@echo off
REM Builds MeteoFranceCycloneGui.jar (executable). Requires a JDK 17+.
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes
javac --release 17 -encoding UTF-8 -d build\classes MeteoFranceCycloneGui.java || exit /b 1
jar --create --file MeteoFranceCycloneGui.jar --main-class MeteoFranceCycloneGui -C build\classes . || exit /b 1
rmdir /s /q build
echo Built MeteoFranceCycloneGui.jar - run it with: java -jar MeteoFranceCycloneGui.jar
