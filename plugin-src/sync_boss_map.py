"""테스트 서버의 보스 지역(입구 대전당, 고목·서리 전투장)을 본서버 월드에 같은 청크째 복사한다.

사용:  python sync_boss_map.py          (미리보기: 바뀔 청크 수만 보여 준다)
       python sync_boss_map.py apply    (본서버가 꺼져 있어야 한다. 바뀌는 지역 파일은 backups 에 먼저 복사한다)

범위는 구조물(structures/boss_*.json)의 원점+bounds 를 청크에 맞춰 넓힌 것이다. 광장은 포함되지 않는다.
복사 대상: region(블록), entities(엔티티), poi(주민 직업 블록). entities·poi 는 테스트에 해당 청크가 없으면 본서버 것도 지운다.
"""
import json
import os
import shutil
import socket
import struct
import sys
import time

TEST = r"C:\Users\junmi\WoodhavenTestServer\woodhaven"
LIVE = r"C:\Users\junmi\WoodhavenServer\woodhaven"
STRUCT = r"C:\Users\junmi\WoodhavenServer\plugins\WoodhavenCore\structures"
BACKUP = r"C:\Users\junmi\WoodhavenServer\backups\before_bossmap_sync_1118"
NAMES = ("boss_hub", "boss_sky_root", "boss_sky_frost")


def boxes():
    out = []
    for n in NAMES:
        d = json.load(open(os.path.join(STRUCT, n + ".json"), encoding="utf-8"))
        o, b = d["origin"], d["bounds"]
        out.append((n, o[0] + b[0], o[2] + b[2], o[0] + b[3], o[2] + b[5]))
    return out


def chunk_set():
    s = {}
    for n, x0, z0, x1, z1 in boxes():
        for cx in range(x0 // 16, x1 // 16 + 1):
            for cz in range(z0 // 16, z1 // 16 + 1):
                s[(cx, cz)] = n
    return s


def read_region(path):
    """idx → (압축방식, 데이터, 타임스탬프). 파일이 없으면 빈 dict"""
    if not os.path.exists(path):
        return {}
    data = open(path, "rb").read()
    out = {}
    for i in range(1024):
        off = int.from_bytes(data[i * 4:i * 4 + 3], "big")
        cnt = data[i * 4 + 3]
        if off == 0:
            continue
        ts = struct.unpack_from(">I", data, 4096 + i * 4)[0]
        pos = off * 4096
        ln = struct.unpack_from(">I", data, pos)[0]
        comp = data[pos + 4]
        if comp > 127:
            raise SystemExit(f"{path}: 바깥 파일(.mcc) 청크가 있어 이 스크립트로 다룰 수 없습니다 (청크 {i})")
        out[i] = (comp, data[pos + 5:pos + 4 + ln], ts)
    return out


def write_region(path, chunks):
    sectors = bytearray()
    header = bytearray(8192)
    nxt = 2
    for i in sorted(chunks):
        comp, payload, ts = chunks[i]
        body = struct.pack(">IB", len(payload) + 1, comp) + payload
        pad = (-len(body)) % 4096
        n = (len(body) + pad) // 4096
        if n > 255:
            raise SystemExit(f"청크가 너무 큽니다 ({i})")
        header[i * 4:i * 4 + 3] = nxt.to_bytes(3, "big")
        header[i * 4 + 3] = n
        struct.pack_into(">I", header, 4096 + i * 4, ts)
        sectors += body + b"\0" * pad
        nxt += n
    tmp = path + ".tmp"
    with open(tmp, "wb") as f:
        f.write(header)
        f.write(sectors)
    os.replace(tmp, path)


def server_running():
    s = socket.socket()
    s.settimeout(1)
    try:
        return s.connect_ex(("127.0.0.1", 25565)) == 0
    finally:
        s.close()


def main():
    apply = len(sys.argv) > 1 and sys.argv[1] == "apply"
    cs = chunk_set()
    print("대상 구조물:", [(n, x0, z0, x1, z1) for n, x0, z0, x1, z1 in boxes()])
    print("청크 수:", len(cs), "(구조물별", {n: sum(1 for v in cs.values() if v == n) for n in NAMES}, ")")
    by_region = {}
    for (cx, cz) in cs:
        by_region.setdefault((cx // 32, cz // 32), []).append((cx % 32) + (cz % 32) * 32)
    print("지역 파일:", sorted(by_region))
    if apply and server_running():
        raise SystemExit("본서버가 켜져 있습니다 (25565). 서버를 완전히 끈 뒤 다시 실행하세요.")
    stamp = int(time.time())
    plan = []
    for sub in ("region", "entities", "poi"):
        for (rx, rz), idxs in sorted(by_region.items()):
            name = f"r.{rx}.{rz}.mca"
            tp, lp = os.path.join(TEST, sub, name), os.path.join(LIVE, sub, name)
            t, l = read_region(tp), read_region(lp)
            changed = 0
            for i in idxs:
                if i in t:
                    if sub == "region" or l.get(i, (0, b""))[1] != t[i][1]:
                        l[i] = (t[i][0], t[i][1], stamp)
                        changed += 1
                elif sub != "region" and i in l:
                    del l[i]  # 테스트에 없는 엔티티·poi 는 본서버에서도 지운다
                    changed += 1
            plan.append((sub, name, changed, lp, l))
            print(f"  {sub}/{name}: 청크 {len(idxs)}개 중 바뀜 {changed}")
    if not apply:
        print("\n미리보기입니다. 실제로 하려면 본서버를 끄고: python sync_boss_map.py apply")
        return
    for sub, name, changed, lp, l in plan:
        if changed == 0:
            continue
        if os.path.exists(lp):
            dst = os.path.join(BACKUP, sub)
            os.makedirs(dst, exist_ok=True)
            shutil.copy2(lp, os.path.join(dst, name))
        write_region(lp, l)
    print("\n적용 완료. 백업:", BACKUP)


main()
