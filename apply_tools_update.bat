@echo off
chcp 65001 >nul
set L=C:\Users\junmi\WoodhavenServer
set T=C:\Users\junmi\WoodhavenTestServer
set B=%L%\backups\before_tools_1123
mkdir "%B%" 2>nul
copy /y "%L%\plugins\WoodhavenCore.jar" "%B%\WoodhavenCore.jar"
xcopy /e /i /y "%L%\woodhaven\datapacks\woodhaven_enchants" "%B%\woodhaven_enchants" >nul
copy /y "%T%\plugins\WoodhavenCore.jar" "%L%\plugins\WoodhavenCore.jar"
python -X utf8 "%L%\plugin-src\build_datapack.py" live
cd /d "%L%"
start "" "%L%\start.bat"
