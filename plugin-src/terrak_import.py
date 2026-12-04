"""테라크(돌·모래 정령 보스) 에셋을 테스트 서버에 넣는다. build_pack.py 전체 빌드가 실패하므로 pack.zip 에 파일을 직접 주입한다.

에셋(Codex 산출물, 데이터로만 읽는다): ASSETS/terrak_stone_spirit_v1 (보스 모델 8부위), terrak_encounter_v1 (FX 27종, 신전 맵)
 - 보스 부위: assets/woodhaven/models/item/boss/terrak_<부위>.json, items/terrak_<부위>.json (모델 id woodhaven:terrak_<부위>)
   텍스처는 아틀라스에 들어가도록 item/ 아래로 옮긴다 (woodhaven:boss/terrak → woodhaven:item/boss/terrak). 좌표는 그대로(바닥 y=0, 가운데 8,8)
 - FX: models/item/terrak_fx/<이름>.json, items/terrak_fx_<이름>.json (모델 id woodhaven:terrak_fx_<이름>, fx_ 는 뗀다)
   FX 는 기준점이 (0,0,0) 이라서 x·z 를 +8 옮겨 바닥 가운데가 (8,0,8) 이 되게 한다 (IgnisFx 와 같은 놓는 방식)
 - 제단 보스 선택 그림(boss_ui.py)에 테라크 카드를 더해 boss_ui0~5.png 와 font/boss_ui.json 을 다시 만든다
 - 신전 맵(terrak_temple.schem) → 구조물 JSON (structures/boss_sky_terrak.json, /wh build 와 같은 형식)

사용:  python terrak_import.py check            (검사만)
       python terrak_import.py java             (src/.../TerrakFxParts.java 생성)
       python terrak_import.py pack             (테스트 서버 pack.zip 에 주입, 원본은 pack.zip.bak-before-terrak 로 한 번 복사)
       python terrak_import.py struct           (테스트 서버 structures/boss_sky_terrak.json 생성)
"""
import gzip
import io
import json
import shutil
import struct
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).parent
ASSETS = Path(r"C:\Users\junmi\Documents\Codex\2026-11-17\dl\outputs")
MODEL_DIR = ASSETS / "terrak_stone_spirit_v1"
ENC_DIR = ASSETS / "terrak_encounter_v1"
TEST = Path(r"C:\Users\junmi\WoodhavenTestServer\plugins\WoodhavenCore")
NS = "woodhaven"
PARTS = ["torso", "head", "arml", "armr", "glow", "float_stones", "sand_vortex", "held_boulder"]
PLUS_PARTS = ["plate_l", "plate_r", "core_heart", "orbit_rocks"]  # terrak_model_plus.py 가 만드는 보강 부위

# 신전을 놓는 자리: 보스 기준점(맵 좌표 0,65,0 의 바닥 0,64,0)이 월드의 ARENA_CENTER 에 온다. 이그니스·나르가스처럼 높이 200 하늘
ARENA_CENTER = (6366, 200, 518)
STRUCT_NAME = "boss_sky_terrak"


def load_json(p):
    return json.loads(Path(p).read_text(encoding="utf-8"))


def check_elements(name, els, errors, limit):
    if len(els) > limit:
        errors.append(f"{name}: 큐브 {len(els)}개 (> {limit})")
    for e in els:
        for v in e["from"] + e["to"]:
            if v < -16 or v > 32:
                errors.append(f"{name}/{e.get('name')}: 좌표 {v}")
                break
        r = e.get("rotation")
        if r and (r["angle"] % 22.5 or abs(r["angle"]) > 45):
            errors.append(f"{name}/{e.get('name')}: 회전 {r}")


def boss_models(errors):
    out = {}
    for p in PARTS:
        m = load_json(MODEL_DIR / "parts" / f"{p}.json")
        check_elements("terrak_" + p, m["elements"], errors, 400)
        tex = f"{NS}:item/boss/terrak"
        model = {"textures": {"0": tex, "particle": tex}, "elements": m["elements"]}
        for e in model["elements"]:
            for fc in e["faces"].values():
                if fc["texture"] != "#0":
                    errors.append(f"terrak_{p}: 텍스처 {fc['texture']}")
        out[p] = model
    sys.path.insert(0, str(HERE))
    import terrak_model_plus
    plus = terrak_model_plus.parts()
    for p in PLUS_PARTS:
        check_elements("terrak_" + p, plus[p], errors, 400)
        tex = f"{NS}:item/boss/terrak"
        out[p] = {"textures": {"0": tex, "particle": tex}, "elements": plus[p]}
    return out


def fx_models(errors):
    man = load_json(ENC_DIR / "fx" / "fx_manifest.json")
    out = {}
    for part in man["parts"]:
        name = part["name"]
        m = load_json(ENC_DIR / "fx" / f"{name}.json")
        els = json.loads(json.dumps(m["elements"]))
        # 기준점 (0,0,0) → 아이템 모델 가운데 (8,0,8). 길어서 -16..32 를 넘는 모델은 덜 옮기고, 덜 옮긴 양(offset)을 Java 쪽 변환에서 되돌린다
        shift = []
        for ax in (0, 2):
            lo = min(min(e["from"][ax], e["to"][ax]) for e in els)
            hi = max(max(e["from"][ax], e["to"][ax]) for e in els)
            sh = 8.0
            if hi + sh > 32:
                sh = 32 - hi
            if lo + sh < -16:
                sh = -16 - lo
            shift.append(sh)
        for e in els:
            for i, ax in enumerate((0, 2)):
                e["from"][ax] += shift[i]
                e["to"][ax] += shift[i]
            r = e.get("rotation")
            if r:
                r["origin"][0] += shift[0]
                r["origin"][2] += shift[1]
            for fc in e["faces"].values():
                if fc["texture"] not in ("#0", "#1"):
                    errors.append(f"{name}: 텍스처 {fc['texture']}")
        part = dict(part, offset=[round(8 - shift[0], 4), round(8 - shift[1], 4)])
        check_elements(name, els, errors, 150)
        model = {"textures": {"0": f"{NS}:item/terrak_fx/terrak_fx_stone", "1": f"{NS}:item/terrak_fx/terrak_fx_glow",
                              "particle": f"{NS}:item/terrak_fx/terrak_fx_stone"}, "elements": els}
        short = name[3:] if name.startswith("fx_") else name
        out[short] = (model, part)
    return out


def boss_ui_files():
    """제단 그림 창: boss_ui.BOSSES 에 테라크를 더해 다시 그린다 (boss_art/terrak.png 는 실제 렌더에서 만든다)"""
    from PIL import Image
    art = HERE / "boss_art" / "terrak.png"
    if not art.exists():  # 1400x1150 렌더 → 카드 그림 비율(1199x1247 을 위 30 아래로 잘라 쓴다)
        src = Image.open(MODEL_DIR / "preview_3quarter.png").convert("RGB")
        w = int(src.height * 1199 / 1247)
        x0 = (src.width - w) // 2
        crop = src.crop((x0, 0, x0 + w, src.height)).resize((1200, 1248), Image.LANCZOS)
        canvas = Image.new("RGB", (1200, 1310), crop.getpixel((4, 4)))
        canvas.paste(crop, (0, 30))
        canvas.save(art)
    sys.path.insert(0, str(HERE))
    import boss_ui
    if not any(b[2] == "terrak" for b in boss_ui.BOSSES):
        boss_ui.BOSSES.append(("테라크", "모래 신전의 정령", "terrak", (214, 168, 92), False))
    files = {}
    providers = [{"type": "space", "advances": {"\uf808": -8}}]
    for i in range(len(boss_ui.BOSSES)):
        buf = io.BytesIO()
        boss_ui.build(i).save(buf, "PNG")
        files[f"assets/{NS}/textures/font/boss_ui{i}.png"] = buf.getvalue()
        providers.append({"type": "bitmap", "file": f"{NS}:font/boss_ui{i}.png", "ascent": 13, "height": 256,
                          "chars": [chr(0xE010 + i)]})
    files[f"assets/{NS}/font/boss_ui.json"] = json.dumps({"providers": providers}).encode()
    return files


def pack_files():
    errors = []
    boss = boss_models(errors)
    fx = fx_models(errors)
    if errors:
        raise SystemExit("검사 실패:\n" + "\n".join(errors[:30]))
    files = {}
    files[f"assets/{NS}/textures/item/boss/terrak.png"] = (MODEL_DIR / "terrak.png").read_bytes()
    for p, model in boss.items():
        files[f"assets/{NS}/models/item/boss/terrak_{p}.json"] = json.dumps(model).encode()
        files[f"assets/{NS}/items/terrak_{p}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:item/boss/terrak_{p}"}}).encode()
    files[f"assets/{NS}/textures/item/terrak_fx/terrak_fx_stone.png"] = (ENC_DIR / "fx" / "terrak_fx_stone.png").read_bytes()
    files[f"assets/{NS}/textures/item/terrak_fx/terrak_fx_glow.png"] = (ENC_DIR / "fx" / "terrak_fx_glow.png").read_bytes()
    for short, (model, _) in fx.items():
        files[f"assets/{NS}/models/item/terrak_fx/{short}.json"] = json.dumps(model).encode()
        files[f"assets/{NS}/items/terrak_fx_{short}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:item/terrak_fx/{short}"}}).encode()
    files.update(boss_ui_files())
    files.update(item_files())
    files.update(fx_plus_files())
    return files, boss, fx


FX_PLUS = ["quicksand_pit", "sun_beam", "prison_shell", "sandling", "statue_eyes", "sun_mirror"]  # terrak_fx_plus.py (3페이즈 패턴용 연출)


def fx_plus_files():
    files = {}
    for n in FX_PLUS:
        d = HERE / "models" / "terrak_fx_plus" / n
        if not (d / f"{n}.json").exists():
            raise SystemExit(f"연출 모델이 없습니다: {d} (먼저 python terrak_fx_plus.py)")
        files[f"assets/{NS}/models/item/terrak_fx/{n}.json"] = (d / f"{n}.json").read_bytes()
        files[f"assets/{NS}/textures/item/terrak_fx/plus_{n}.png"] = (d / f"{n}.png").read_bytes()
        files[f"assets/{NS}/items/terrak_fx_{n}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:item/terrak_fx/{n}"}}).encode()
    return files


def item_files():
    """테라크 열쇠·진행 재료·강화석 10종 (terrak_items.py 가 models/terrak_items/<이름>/ 에 만든다). CustomItems 가 붙이는 모델 id = 서버 아이템 id"""
    import terrak_items
    files = {}
    for it_id, server_id in terrak_items.SERVER_ID.items():
        d = HERE / "models" / "terrak_items" / it_id
        if not (d / f"{it_id}.json").exists():
            raise SystemExit(f"아이템 모델이 없습니다: {d} (먼저 python terrak_items.py)")
        files[f"assets/{NS}/models/item/{server_id}.json"] = (d / f"{it_id}.json").read_bytes()
        files[f"assets/{NS}/textures/item/terrak/{it_id}.png"] = (d / f"{it_id}.png").read_bytes()
        files[f"assets/{NS}/items/{server_id}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:item/{server_id}"}}).encode()
    return files


def table_ui_files(zip_path):
    """강화대·열쇠 제작대 그림 창(table_ui.py, 테라크 화면 21·22 추가)을 다시 그린다. 글꼴의 간격 문자(space)는 팩에 있던 것을 그대로 쓴다"""
    sys.path.insert(0, str(HERE))
    import table_ui
    with zipfile.ZipFile(zip_path) as z:
        old = json.loads(z.read(f"assets/{NS}/font/table_ui.json"))
    providers = [p for p in old["providers"] if p.get("type") == "space"]
    files = {}
    for i in range(len(table_ui.SCREENS)):
        buf = io.BytesIO()
        table_ui.build(i).save(buf, "PNG")
        files[f"assets/{NS}/textures/font/table_ui{i}.png"] = buf.getvalue()
        providers.append({"type": "bitmap", "file": f"{NS}:font/table_ui{i}.png", "ascent": 13, "height": 256, "chars": [chr(0xE020 + i)]})
    files[f"assets/{NS}/font/table_ui.json"] = json.dumps({"providers": providers}).encode()
    return files


def inject(zip_path, files):
    zip_path = Path(zip_path)
    bak = zip_path.with_name(zip_path.name + ".bak-before-terrak")
    if not bak.exists():
        shutil.copy2(zip_path, bak)
    tmp = zip_path.with_name(zip_path.name + ".tmp")
    replaced = 0
    with zipfile.ZipFile(zip_path) as src, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as dst:
        for info in src.infolist():
            if info.filename in files:
                replaced += 1
                continue
            dst.writestr(info, src.read(info.filename))
        for name, data in sorted(files.items()):
            dst.writestr(name, data)
    tmp.replace(zip_path)
    return replaced


def java(fx):
    lines = ["package kr.woodhaven.core;", "", "import java.util.Map;", "",
             "/** terrak_import.py 가 만든 파일 (직접 고치지 마세요). 테라크 FX 모델 이름 -> 게임 속 크기에 맞춘 기본 배율 (x, y, z: fx_manifest 의 suggested_display_scale).",
             " *  모델 id 는 woodhaven:terrak_fx_<이름>, 모델 바닥 가운데가 놓은 자리에 온다 */",
             "final class TerrakFxParts {", "    static final Map<String, float[]> SCALE = Map.ofEntries("]
    rows = []
    for short, (_, part) in fx.items():
        s = part["suggested_display_scale"]
        rows.append(f'            Map.entry("{short}", new float[]{{{s[0]:.4f}f, {s[1]:.4f}f, {s[2]:.4f}f}})')
    for n in FX_PLUS:  # terrak_fx_plus.py: 16픽셀 = 1칸으로 만든 모델 (배율은 코드에서)
        rows.append(f'            Map.entry("{n}", new float[]{{1f, 1f, 1f}})')
    lines.append(",\n".join(rows))
    lines += ["    );", "", "    /** 모델을 아이템 가운데로 덜 옮긴 양(모델 픽셀 x, z): 변환 이동으로 되돌린다 (대부분 0) */",
              "    static final Map<String, float[]> OFFSET = Map.ofEntries("]
    rows = [f'            Map.entry("{short}", new float[]{{{part["offset"][0]:.4f}f, {part["offset"][1]:.4f}f}})'
            for short, (_, part) in fx.items()]
    lines.append(",\n".join(rows))
    lines += ["    );", "", "    private TerrakFxParts() {", "    }", "}", ""]
    return "\n".join(lines)


# ------------------------------------------------------------ 신전 맵 (Sponge schematic v2)

def _nbt(buf, pos, tag):
    if tag == 1:
        return struct.unpack_from(">b", buf, pos)[0], pos + 1
    if tag == 2:
        return struct.unpack_from(">h", buf, pos)[0], pos + 2
    if tag == 3:
        return struct.unpack_from(">i", buf, pos)[0], pos + 4
    if tag == 4:
        return struct.unpack_from(">q", buf, pos)[0], pos + 8
    if tag == 5:
        return struct.unpack_from(">f", buf, pos)[0], pos + 4
    if tag == 6:
        return struct.unpack_from(">d", buf, pos)[0], pos + 8
    if tag == 7:
        n = struct.unpack_from(">i", buf, pos)[0]
        return bytes(buf[pos + 4:pos + 4 + n]), pos + 4 + n
    if tag == 8:
        n = struct.unpack_from(">H", buf, pos)[0]
        return bytes(buf[pos + 2:pos + 2 + n]).decode("utf-8"), pos + 2 + n
    if tag == 9:
        et, n = buf[pos], struct.unpack_from(">i", buf, pos + 1)[0]
        pos += 5
        out = []
        for _ in range(n):
            v, pos = _nbt(buf, pos, et)
            out.append(v)
        return out, pos
    if tag == 10:
        out = {}
        while True:
            t = buf[pos]
            pos += 1
            if t == 0:
                return out, pos
            n = struct.unpack_from(">H", buf, pos)[0]
            name = bytes(buf[pos + 2:pos + 2 + n]).decode("utf-8")
            out[name], pos = _nbt(buf, pos + 2 + n, t)
    if tag == 11:
        n = struct.unpack_from(">i", buf, pos)[0]
        return list(struct.unpack_from(">%di" % n, buf, pos + 4)), pos + 4 + 4 * n
    if tag == 12:
        n = struct.unpack_from(">i", buf, pos)[0]
        return list(struct.unpack_from(">%dq" % n, buf, pos + 4)), pos + 4 + 8 * n
    raise ValueError(f"NBT tag {tag}")


def load_schem(path):
    buf = gzip.open(path, "rb").read()
    n = struct.unpack_from(">H", buf, 1)[0]
    root, _ = _nbt(buf, 3 + n, 10)
    root = root.get("Schematic", root)
    w, h, l = root["Width"] & 0xFFFF, root["Height"] & 0xFFFF, root["Length"] & 0xFFFF
    names = [None] * (max(root["Palette"].values()) + 1)
    for k, v in root["Palette"].items():
        names[v] = k
    vals, data, i = [], root["BlockData"], 0
    while i < len(data):
        v = s = 0
        while True:
            b = data[i]
            i += 1
            v |= (b & 0x7F) << s
            s += 7
            if not b & 0x80:
                break
        vals.append(v)
    if len(vals) != w * h * l:
        raise SystemExit(f"블록 수가 맞지 않습니다: {len(vals)} != {w * h * l}")
    return w, h, l, root.get("Offset", [0, 0, 0]), names, vals, root.get("BlockEntities", [])


def structure():
    man = load_json(ENC_DIR / "map" / "arena_manifest.json")
    w, h, l, off, names, vals, bes = load_schem(ENC_DIR / "map" / "terrak_temple.schem")
    if [w, h, l] != man["dimensions"] or list(off) != man["origin"]:
        raise SystemExit(f"맵 크기·원점이 manifest 와 다릅니다: {[w, h, l]} {off}")
    if bes:
        raise SystemExit("블록 엔티티(상자·표지판 등)가 있는 맵은 이 변환으로 옮기지 않습니다")
    import terrak_map_detail  # 신전 장식 (전투 바닥·발판 자리·천장 높이는 그대로)
    names, vals, rep = terrak_map_detail.detail(w, h, l, off, names, vals)
    print("신전 장식:", rep)
    floor_y = man["floor_y"]
    cx, cy, cz = ARENA_CENTER
    # 맵 좌표 (x,y,z) → 월드 (cx + x, cy + (y - floor_y), cz + z). 구조물 원점 = 맵 최소 모서리
    origin = [cx + off[0], cy + (off[1] - floor_y), cz + off[2]]
    used, blocks = {}, []
    for idx, v in enumerate(vals):
        name = names[v]
        if name in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air"):
            continue
        x = idx % w
        z = (idx // w) % l
        y = idx // (w * l)
        if name not in used:
            used[name] = len(used)
        blocks.append([x, y, z, used[name]])
    bounds = [0, 0, 0, w - 1, h - 1, l - 1]
    return {"name": "테라크의 모래 신전 (terrak_encounter_v1/map/terrak_temple.schem)", "world": "woodhaven",
            "origin": origin, "clear": [bounds], "palette": list(used.keys()), "blocks": blocks,
            "signs": [], "npcs": [], "bounds": bounds}


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "check"
    files, boss, fx = pack_files() if cmd in ("check", "pack", "java") else ({}, {}, {})
    if cmd == "check":
        print(len(files), "files, 보스 부위", len(boss), "FX", len(fx), "검사 통과")
    elif cmd == "java":
        (HERE / "src" / "kr" / "woodhaven" / "core" / "TerrakFxParts.java").write_text(java(fx), encoding="utf-8")
        print("TerrakFxParts.java written,", len(fx), "fx")
    elif cmd == "pack":
        target = Path(sys.argv[2]) if len(sys.argv) > 2 else TEST / "pack.zip"
        files.update(table_ui_files(target))
        n = inject(target, files)
        print(f"{target}: {len(files)}개 주입 (그중 기존 파일 교체 {n}개)")
    elif cmd == "struct":
        s = structure()
        target = Path(sys.argv[2]) if len(sys.argv) > 2 else TEST / "structures" / (STRUCT_NAME + ".json")
        target.write_text(json.dumps(s, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        print(f"{target}: 블록 {len(s['blocks'])}, 팔레트 {len(s['palette'])}, 원점 {s['origin']}")
    else:
        raise SystemExit(__doc__)
