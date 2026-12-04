@echo off
rem Run while the server is stopped: zips the 3 woodhaven worlds into backups\ with a timestamp
cd /d "%~dp0"
if not exist backups mkdir backups
for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd_HHmm"') do set STAMP=%%i
powershell -NoProfile -Command "Compress-Archive -Path woodhaven,woodhaven_nether,woodhaven_the_end -DestinationPath backups\woodhaven_%STAMP%.zip"
echo Backup done: backups\woodhaven_%STAMP%.zip
pause
