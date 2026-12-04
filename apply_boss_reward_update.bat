@echo off
chcp 65001 >nul
set L=C:\Users\junmi\WoodhavenServer
set T=C:\Users\junmi\WoodhavenTestServer
set B=%L%\backups\before_stack_1124
mkdir "%B%" 2>nul
copy /y "%L%\plugins\WoodhavenCore.jar" "%B%\WoodhavenCore.jar"
copy /y "%T%\plugins\WoodhavenCore.jar" "%L%\plugins\WoodhavenCore.jar"
copy /y "%L%\plugins\WoodhavenCore\pack.zip" "%B%\pack.zip"
copy /y "%T%\plugins\WoodhavenCore\pack.zip" "%L%\plugins\WoodhavenCore\pack.zip"
cd /d "%L%"
start "" "%L%\start.bat"
