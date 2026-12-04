@echo off
chcp 65001 >nul
set L=C:\Users\junmi\WoodhavenServer
set T=C:\Users\junmi\WoodhavenTestServer
set B=%L%\backups\before_farm_1124
mkdir "%B%" 2>nul
copy /y "%L%\plugins\WoodhavenCore.jar" "%B%\WoodhavenCore.jar"
copy /y "%L%\plugins\WoodhavenCore\shops.yml" "%B%\shops.yml"
copy /y "%L%\plugins\WoodhavenCore\pack.zip" "%B%\pack.zip"
copy /y "%L%\plugins\WoodhavenCore\config.yml" "%B%\config.yml"
copy /y "%T%\plugins\WoodhavenCore.jar" "%L%\plugins\WoodhavenCore.jar"
copy /y "%T%\plugins\WoodhavenCore\pack.zip" "%L%\plugins\WoodhavenCore\pack.zip"
python -X utf8 "%L%\update_staging\patch_live_shops.py" "%L%\plugins\WoodhavenCore\shops.yml"
cd /d "%L%"
start "" "%L%\start.bat"
