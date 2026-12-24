@echo off
cd /d "%~dp0"
if not exist node_modules (
  echo [SETUP] Installing discord.js ...
  call npm install
  if errorlevel 1 (
    echo [ERROR] npm install failed. Check Node.js installation.
    pause
    exit /b 1
  )
)
echo [START] Starting Isekai Jinro Discord VC Bot...
node bot.js
pause
