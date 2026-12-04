"""월드 region 파일에서 실제 블록(섹션 팔레트)과 상인 NPC 위치를 읽는다. 읽기 전용.

load_blocks(world_dir, x0, y0, z0, x1, y1, z1) → dict[(x, y, z)] = "minecraft:블록" (공기는 뺀다)
villagers(world_dir, x0, z0, x1, z1) → [(x, y, z, 이름, 상점 id)]
"""
import io
import struct
import zlib
from pathlib import Path

import nbtlib


def _chunk(region_dir, cx, cz):
    f = Path(region_dir) / f"r.{cx >> 5}.{cz >> 5}.mca"
    if not f.exists():
        return None
    data = f.read_bytes()
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    off = int.from_bytes(data[i:i + 3], "big") * 4096
    if off == 0:
        return None
    length, comp = struct.unpack(">IB", data[off:off + 5])
    raw = data[off + 5:off + 4 + length]
    raw = zlib.decompress(raw) if comp == 2 else raw
    return nbtlib.File.parse(io.BytesIO(raw))


def _state(p):
    name = str(p["Name"])
    if "Properties" in p:
        props = ",".join(f"{k}={v}" for k, v in sorted(p["Properties"].items()))
        return f"{name}[{props}]"
    return name


def load_blocks(world_dir, x0, y0, z0, x1, y1, z1):
    out = {}
    for cz in range(z0 >> 4, (z1 >> 4) + 1):
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            c = _chunk(Path(world_dir) / "region", cx, cz)
            if c is None:
                continue
            for sec in c["sections"]:
                sy = int(sec["Y"])
                if sy * 16 + 15 < y0 or sy * 16 > y1 or "block_states" not in sec:
                    continue
                bs = sec["block_states"]
                pal = [_state(p) for p in bs["palette"]]
                if "data" not in bs:
                    idx = [0] * 4096
                else:
                    bits = max(4, (len(pal) - 1).bit_length())
                    per = 64 // bits
                    mask = (1 << bits) - 1
                    idx = []
                    for v in bs["data"]:
                        v = int(v) & 0xFFFFFFFFFFFFFFFF
                        for k in range(per):
                            idx.append((v >> (k * bits)) & mask)
                for n in range(4096):
                    lx, lz, ly = n & 15, (n >> 4) & 15, n >> 8
                    x, y, z = cx * 16 + lx, sy * 16 + ly, cz * 16 + lz
                    if not (x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1):
                        continue
                    s = pal[idx[n]]
                    if s not in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air"):
                        out[(x, y, z)] = s
    return out


def villagers(world_dir, x0, z0, x1, z1):
    found = []
    for cz in range(z0 >> 4, (z1 >> 4) + 1):
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            c = _chunk(Path(world_dir) / "entities", cx, cz)
            if c is None:
                continue
            for e in c.get("Entities", []):
                if str(e.get("id")) != "minecraft:villager":
                    continue
                pos = [float(v) for v in e["Pos"]]
                pdc = e.get("BukkitValues", {})
                shop = str(pdc.get("woodhavencore:shop", ""))
                name = str(e.get("CustomName", ""))
                found.append((round(pos[0], 1), round(pos[1], 1), round(pos[2], 1), name[:60], shop))
    return found
