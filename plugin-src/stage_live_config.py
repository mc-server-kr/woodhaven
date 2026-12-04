"""본섭 config 에 moon_witch 전투장 항목을 더해 update_staging/config.yml 로 만든다 (다른 설정은 본섭 그대로)."""
live = r"C:\Users\junmi\WoodhavenServer\plugins\WoodhavenCore\config.yml"
out = r"C:\Users\junmi\WoodhavenServer\update_staging\config.yml"
b = open(live, "rb").read().decode("utf-8")
assert "moon_witch" not in b
add = ("    - boss: moon_witch\r\n      world: woodhaven\r\n      altar: [2466, 73, 218]\r\n"
       "      center: [3066, 200, 518]   # 달빛 마녀의 하늘 섬 (서리 거인에서 동쪽 300칸). 구조물: /wh build boss_sky_witch confirm\r\n"
       "      radius: 52\r\n      protect: 80\r\n      hub-radius: 14\r\n      hub-protect: 44\r\n")
j = b.index("# 무기 스킬")
pre = b[:j].rstrip("\r\n") + "\r\n"
open(out, "wb").write((pre + add + "\r\n" + b[j:]).encode("utf-8"))
print("ok")
