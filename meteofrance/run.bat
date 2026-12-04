@echo off
REM Double-click this file to start the Meteo-France cyclone tester.
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java was not found on this computer.
  echo Install Java 17 or newer, e.g. from https://adoptium.net/ , then try again.
  pause
  exit /b 1
)
java -jar MeteoFranceCycloneGui.jar
if errorlevel 1 (
  echo.
  echo The app failed to start. Your Java version:
  java -version
  echo This app needs Java 17 or newer: https://adoptium.net/
  pause
)
