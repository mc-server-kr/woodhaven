"""총 DPS 계산 (Guns.java 수치 기준). 한 판에 보스 체력(유효)을 깎는 속도"""
# id: damage, headMult, interval, mag, reload, pellets, pierce, burst
G = {
    "pistol": (6, 1.75, 4, 12, 30, 1, 0, 1),
    "revolver": (12, 2.0, 12, 6, 50, 1, 0, 1),
    "assault_rifle": (5, 1.5, 2, 30, 45, 1, 0, 3),
    "shotgun": (3, 1.25, 16, 6, 50, 8, 0, 1),
    "sniper": (24, 2.5, 30, 5, 60, 1, 3, 1),
    "hunting_rifle": (10, 1.75, 16, 8, 50, 1, 0, 1),
}


def cycle_ticks(g, hawk):
    dmg, hm, iv, mag, rl, pel, pi, burst = g
    if burst > 1:
        # 점사: 발 사이 interval, 마지막 발 뒤 max(interval, 6)
        per_burst = (burst - 1) * iv + max(iv, 6)
        shots = mag
        t = shots / burst * per_burst
    else:
        t = mag * max(iv, 4 if iv < 4 else iv)  # 우클릭 유지 4틱 간격이 하한
    if not hawk:
        t += rl
    return t, mag


def dps(g, mult, hawk, head=0.0, hit=1.0):
    dmg, hm, iv, mag, rl, pel, pi, burst = g
    t, shots = cycle_ticks(g, hawk)
    if hawk:  # 매의 눈: 탄을 안 쓰므로 재장전 없이 계속 쏜다 (간격만)
        per = ((burst - 1) * iv + max(iv, 6)) / burst if burst > 1 else max(iv, 4)
        per_shot_ticks = per
        rate = 20 / per_shot_ticks
    else:
        rate = shots / (t / 20)
    per_shot = dmg * pel * mult * (1 + head * (hm - 1)) * hit
    return per_shot * rate


def scenarios():
    # (이름, 사냥 레벨, 강화, 매의 눈 상시?)
    return [
        ("초반 (사냥1, +0)", 1, 0, False),
        ("중반 (사냥25, +3)", 25, 3, False),
        ("후반 (사냥40, +7)", 40, 7, False),
        ("만렙 (사냥50, +10, 매의눈)", 50, 10, True),
    ]


if __name__ == "__main__":
    print("총 한 발 기준 / 지속 DPS (몸통 100% 명중, 재장전 포함; 만렙은 매의 눈 상시)")
    for name, hl, enh, hawk in scenarios():
        mult = (1 + hl * 0.006) * (1 + [0,.08,.18,.30,.44,.60,.80,1.04,1.32,1.64,2.0][enh]) * ((1.5 if hl >= 50 else 1.25) if hawk else 1)
        row = {k: dps(v, mult, hawk) for k, v in G.items()}
        print(f"{name:28s} mult={mult:4.2f}  " + "  ".join(f"{k}={v:5.1f}" for k, v in row.items()))
