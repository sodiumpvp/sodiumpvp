@echo off
rem No-Docker launcher for Windows. Requires Java 25+ (https://adoptium.net/temurin/releases/?version=25)
rem Usage: start.bat [memory]   e.g. start.bat 4G   (default 2G)
setlocal
set "MEMORY=%~1"
if "%MEMORY%"=="" set "MEMORY=2G"
cd /d "%~dp0"
if not exist server\plugins mkdir server\plugins

if not exist server\paper.jar (
  echo Downloading Paper 26.3 ...
  powershell -Command "Invoke-WebRequest -Uri 'https://fill-data.papermc.io/v1/objects/2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364/paper-26.3-273.jar' -OutFile 'server\paper.jar'"
)
if not exist server\plugins\Geyser-Spigot.jar (
  echo Downloading Geyser ...
  powershell -Command "Invoke-WebRequest -Uri 'https://download.geysermc.org/v2/projects/geyser/versions/2.12.2/builds/1333/downloads/spigot' -OutFile 'server\plugins\Geyser-Spigot.jar'"
)
if not exist server\plugins\floodgate-spigot.jar (
  echo Downloading Floodgate ...
  powershell -Command "Invoke-WebRequest -Uri 'https://download.geysermc.org/v2/projects/floodgate/versions/2.2.5/builds/141/downloads/spigot' -OutFile 'server\plugins\floodgate-spigot.jar'"
)
if not exist server\plugins\LuckPerms-Bukkit.jar (
  echo Downloading LuckPerms ...
  powershell -Command "Invoke-WebRequest -Uri 'https://cdn.modrinth.com/data/Vebnzrzj/versions/kDV5uNjT/LuckPerms-Bukkit-5.5.95.jar' -OutFile 'server\plugins\LuckPerms-Bukkit.jar'"
)
if not exist server\plugins\worldedit-bukkit.jar (
  echo Downloading WorldEdit ...
  powershell -Command "Invoke-WebRequest -Uri 'https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar' -OutFile 'server\plugins\worldedit-bukkit.jar'"
)
if not exist server\plugins\ViaVersion.jar (
  echo Downloading ViaVersion ...
  powershell -Command "Invoke-WebRequest -Uri 'https://cdn.modrinth.com/data/P1OZGk5p/versions/pUWEudRB/ViaVersion-5.13.0.jar' -OutFile 'server\plugins\ViaVersion.jar'"
)
if not exist mcxboxbroadcast\config mkdir mcxboxbroadcast\config
if not exist mcxboxbroadcast\config\config.yml copy deploy\mcxboxbroadcast-config.yml mcxboxbroadcast\config\config.yml
if "%MCXBOXBROADCAST%" NEQ "off" (
  if not exist mcxboxbroadcast\MCXboxBroadcastStandalone.jar (
    echo Downloading MCXboxBroadcast standalone ^(Xbox Live broadcast, set MCXBOXBROADCAST=off to skip^) ...
    powershell -Command "Invoke-WebRequest -Uri 'https://github.com/MCXboxBroadcast/Broadcaster/releases/download/167/MCXboxBroadcastStandalone.jar' -OutFile 'mcxboxbroadcast\MCXboxBroadcastStandalone.jar'"
  )
  echo Starting MCXboxBroadcast standalone in its own window ...
  start "SodiumPvP MCXboxBroadcast" /D mcxboxbroadcast cmd /c java -jar MCXboxBroadcastStandalone.jar
)
if exist plugins\SodiumPvP.jar copy /Y plugins\SodiumPvP.jar server\plugins\SodiumPvP.jar
if not exist server\server.properties copy server.properties server\server.properties
if not exist server\plugins\Geyser-Spigot mkdir server\plugins\Geyser-Spigot
if not exist server\plugins\Geyser-Spigot\config.yml copy geyser-config.yml server\plugins\Geyser-Spigot\config.yml
if not exist server\eula.txt (
  echo Accepting the Minecraft EULA: https://www.minecraft.net/en-us/eula
  echo eula=true>server\eula.txt
)
java -version 2>nul | findstr /C:"25." >nul || echo WARNING: Java 25+ not found on PATH - install Temurin 25 from adoptium.net
cd server
java -Xms%MEMORY% -Xmx%MEMORY% -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -jar paper.jar nogui
pause
