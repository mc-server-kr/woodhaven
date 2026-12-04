$p = Get-Process -Id 33044 -ErrorAction SilentlyContinue
if ($p) { $p.WaitForExit() }
Start-Sleep -Seconds 3
Start-Process -FilePath "C:\Users\junmi\WoodhavenServer\apply_boss_reward_update.bat" -WindowStyle Hidden
