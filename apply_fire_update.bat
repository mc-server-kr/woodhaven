@echo off
chcp 65001 >nul
set L=C:\Users\junmi\WoodhavenServer
set S=%L%\update_staging
set B=%L%\backups\before_fire_update_1121
netstat -ano | find ":25565" | find "LISTENING" >nul
if not errorlevel 1 (
  echo 본섭이 아직 켜져 있습니다. 서버를 완전히 끈 뒤 다시 실행하세요.
  pause
  exit /b 1
)
mkdir "%B%" 2>nul
mkdir "%B%\structures" 2>nul
copy /y "%L%\plugins\WoodhavenCore.jar" "%B%\WoodhavenCore.jar"
copy /y "%L%\plugins\WoodhavenCore\config.yml" "%B%\config.yml"
copy /y "%L%\plugins\WoodhavenCore\shops.yml" "%B%\shops.yml"
copy /y "%L%\plugins\WoodhavenCore\pack.zip" "%B%\pack.zip"
copy /y "%L%\plugins\Essentials\config.yml" "%B%\essentials_config.yml"
copy /y "%S%\WoodhavenCore.jar" "%L%\plugins\WoodhavenCore.jar"
copy /y "%S%\config.yml" "%L%\plugins\WoodhavenCore\config.yml"
copy /y "%S%\shops.yml" "%L%\plugins\WoodhavenCore\shops.yml"
copy /y "%S%\pack.zip" "%L%\plugins\WoodhavenCore\pack.zip"
copy /y "%S%\essentials_config.yml" "%L%\plugins\Essentials\config.yml"
copy /y "%S%\structures\boss_sky_fire.json" "%L%\plugins\WoodhavenCore\structures\boss_sky_fire.json"
echo.
echo 적용 완료. 본섭을 켠 뒤 OP로 /wh build boss_sky_fire confirm 을 실행하세요 (불 보스 전투장).
echo (되돌리기: backups\before_fire_update_1121 의 파일을 같은 자리에 복사)
pause
