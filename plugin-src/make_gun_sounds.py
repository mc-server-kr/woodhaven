"""CC0 총소리 원본(받은 폴더) → 리소스팩용 짧은 모노 .ogg (sounds_src/gun/).

원본: The Free Firearm Sound Library (CC0), OpenGameArt 재장전 소리 3종 (CC0). 출처는 sounds_src/CREDITS.md.
총마다:
  <총>_fire1/2  가까이서 녹음한 발사음 (첫 발, 두 번째 발) 1.2~2초
  <총>_body     같은 발사음의 낮은 소리만 (묵직한 저음)
  <총>_tail     중거리에서 녹음한 것의 메아리 부분 (멀리 퍼지는 잔향)
마인크래프트에서 위치에 따라 들리려면 모노여야 한다.
실행: python make_gun_sounds.py <받은 폴더>
"""
import subprocess
import sys
from pathlib import Path

import numpy as np

SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(r"C:\Users\junmi\AppData\Local\Temp\whvenv\gunsfx_dl")
LIB = SRC / "x" / "Prepared SFX Library"
OUT = Path(__file__).with_name("sounds_src") / "gun"

# 총: (폴더, 가까이 파일, 중거리 파일, 발사음 길이 초)
GUNS = {
    "pistol": ("Walther PPQ", "X_39P", "X_31P", 1.1),
    "revolver": ("Smith & Wesson 642", "V_27P", "V_22P", 1.4),
    "assault_rifle": ("AR-15", "D_32P", "D_24P", 1.0),
    "shotgun": ("Mossberg", "N_30P", "N_26P", 1.6),
    "sniper": ("Tikka", "W_29P", "W_24P", 2.2),
    "hunting_rifle": ("Marlin 336", "I_22P", "I_17P", 1.8),
}
# 재장전: 이름 → (파일, 시작 초, 길이 초)
RELOAD = {
    "pistol_reload": ("handgun_reload.wav", 0, 1.6),
    "rifle_reload": ("assaultriflereload1.wav", 0, 1.6),
    "generic_reload": ("gunreload1.wav", 0, 1.6),
    "bolt": ("shotguncock.wav", 0, 0.5),
    "shotgun_load": ("sg/ShotgunSounds/Shell in Chamber.mp3", 0, 1.95),
    "shotgun_rack": ("sg/ShotgunSounds/Rack.mp3", 0, 1.13),
}


def load(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", "48000", "-f", "f32le", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).copy()


def onsets(a):
    env = np.convolve(np.abs(a), np.ones(240) / 240, "same")
    th = max(env.max() * 0.25, 0.02)
    out, i = [], 0
    while i < len(env):
        if env[i] > th:
            out.append(i)
            i += 48000 // 2
        i += 1
    return out


def save(a, name, filters=""):
    """잘린 소리 → 정규화 → (필터) → 모노 ogg"""
    a = a / max(1e-6, np.abs(a).max()) * 0.89
    OUT.mkdir(parents=True, exist_ok=True)
    if filters:  # 필터를 먼저 거친 뒤 다시 정규화 (저음만 남기면 소리가 작아지므로)
        a = np.frombuffer(subprocess.run(
            ["ffmpeg", "-v", "error", "-f", "f32le", "-ar", "48000", "-ac", "1", "-i", "-", "-af", filters,
             "-f", "f32le", "-"], input=a.astype(np.float32).tobytes(), capture_output=True, check=True).stdout,
            np.float32).copy()
        a = a / max(1e-6, np.abs(a).max()) * 0.89
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", "48000", "-ac", "1", "-i", "-",
                    "-af", "aresample=44100,alimiter=limit=0.95", "-ac", "1", "-c:a", "libvorbis", "-q:a", "5",
                    str(OUT / f"{name}.ogg")], input=a.astype(np.float32).tobytes(), check=True)


def cut(a, start, length, fade=0.35):
    s = max(0, int(start * 48000))
    seg = a[s:s + int(length * 48000)].copy()
    n = min(len(seg), int(fade * 48000))
    seg[-n:] *= np.linspace(1, 0, n) ** 2
    m = min(len(seg), 96)  # 시작 딸깍 방지
    seg[:m] *= np.linspace(0, 1, m)
    return seg


for gun, (folder, near, mid, length) in GUNS.items():
    a = load(LIB / folder / f"{near}.wav")
    on = onsets(a)
    for k, o in enumerate(on[:2], 1):
        save(cut(a, o / 48000 - 0.004, length), f"{gun}_fire{k}")
    shot = cut(a, on[0] / 48000 - 0.004, min(length, 1.2), fade=0.5)
    save(shot, f"{gun}_body", "lowpass=f=180,lowpass=f=180")  # 낮은 소리만 남긴 묵직한 쿵
    b = load(LIB / folder / f"{mid}.wav")
    o = onsets(b)[0] / 48000
    save(cut(b, o + 0.12, 2.6, fade=1.2), f"{gun}_tail", "highpass=f=120,lowpass=f=2500")  # 메아리
    print(gun, "shots", len(on))

for name, (f, start, length) in RELOAD.items():
    save(cut(load(SRC / f), start, length, fade=0.15), name)
print("done ->", OUT)
