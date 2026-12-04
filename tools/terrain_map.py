"""월드 region 파일의 heightmap을 읽어 마을 터 지형(물/땅 높이)을 분석한다."""
import io
import struct
import sys
import zlib
from pathlib import Path

import nbtlib
import numpy as np

REGION = Path(__file__).resolve().parent.parent / "woodhaven" / "region"
MIN_Y = -64


def read_chunk(cx, cz):
    f = REGION / f"r.{cx >> 5}.{cz >> 5}.mca"
    data = f.read_bytes()
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    off = int.from_bytes(data[i:i + 3], "big") * 4096
    if off == 0:
        return None
    length, comp = struct.unpack(">IB", data[off:off + 5])
    raw = data[off + 5:off + 4 + length]
    raw = zlib.decompress(raw) if comp == 2 else raw
    return nbtlib.File.parse(io.BytesIO(raw))


def unpack(longs, bits=9):
    per = 64 // bits
    mask = (1 << bits) - 1
    out = []
    for v in longs:
        v = int(v) & 0xFFFFFFFFFFFFFFFF
        for k in range(per):
            out.append((v >> (k * bits)) & mask)
    return np.array(out[:256]).reshape(16, 16)  # [z][x]


def load(x0, z0, x1, z1):
    W, H = x1 - x0 + 1, z1 - z0 + 1
    ground = np.full((H, W), np.nan)
    water = np.zeros((H, W), bool)
    for cz in range(z0 >> 4, (z1 >> 4) + 1):
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            c = read_chunk(cx, cz)
            if c is None or str(c.get("Status", "")) not in ("minecraft:full", "full"):
                continue
            hm = c["Heightmaps"]
            mbnl = unpack(hm["MOTION_BLOCKING_NO_LEAVES"]) + MIN_Y - 1
            of = unpack(hm["OCEAN_FLOOR"]) + MIN_Y - 1
            for lz in range(16):
                for lx in range(16):
                    x, z = cx * 16 + lx, cz * 16 + lz
                    if x0 <= x <= x1 and z0 <= z <= z1:
                        ground[z - z0, x - x0] = mbnl[lz, lx]
                        water[z - z0, x - x0] = mbnl[lz, lx] > of[lz, lx]
    return ground, water


if __name__ == "__main__":
    x0, z0, x1, z1 = 1984, 432, 2271, 655
    g, w = load(x0, z0, x1, z1)
    np.savez(Path(__file__).with_suffix(".npz"), ground=g, water=w, origin=(x0, z0))
    step = 4
    print("     " + "".join(str((x0 + i) // 100 % 10) if (x0 + i) % 100 < step else " " for i in range(0, x1 - x0 + 1, step)))
    for r in range(0, z1 - z0 + 1, step):
        row = ""
        for c in range(0, x1 - x0 + 1, step):
            if np.isnan(g[r, c]):
                row += " "
            elif w[r, c]:
                row += "~"
            else:
                h = int(g[r, c])
                row += "." if h <= 64 else "o" if h <= 68 else "O" if h <= 74 else "#"
        print(f"{z0 + r:4d} {row}")
