"""본섭 shops.yml 에 농사·요리 업그레이드 품목을 더한다 (사용자가 본섭에서 직접 고친 가격은 그대로 둔다).
나르가스 재료 분류의 앵무조개 껍데기만 바다 랜턴으로 바꾼다 (열쇠 재료가 바뀌어서). 이미 적용했으면 아무것도 하지 않는다."""
import sys

p = sys.argv[1]
raw = open(p, 'rb').read().decode('utf-8')
nl = '\r\n' if '\r\n' in raw else '\n'
s = raw.replace('\r\n', '\n')
if 'woodhaven:pepper_seeds' in s:
    print('already patched')
    sys.exit(0)


def line(mat, buy, sell):
    return f'          - {{material: "woodhaven:{mat}", buy: {buy}, sell: {sell}}}\n'


a = '          - {material: "woodhaven:strawberry", buy: 372, sell: 150}\n'
assert a in s
s = s.replace(a, a + line('pepper_seeds', 390, 117) + line('garlic_seeds', 340, 102) + line('blueberry_seeds', 450, 135) + line('rice_seeds', 390, 117)
              + line('pepper', 330, 135) + line('garlic', 300, 120) + line('blueberry', 400, 160) + line('rice', 340, 140), 1)

gold_sell = {'tomato': 120, 'cabbage': 480, 'corn': 180, 'onion': 150, 'strawberry': 150, 'pepper': 135, 'garlic': 120, 'blueberry': 160, 'rice': 140}
cat_gold = '      - name: "황금 작물 팔기"\n        icon: GOLD_NUGGET\n        items:\n' + ''.join(
    f'          - {{material: "woodhaven:gold_{k}", buy: 0, sell: {int(v * 2.5)}}}\n' for k, v in gold_sell.items())
a = '      - name: "농기구 · 설비"\n'
assert a in s
s = s.replace(a, cat_gold + a, 1)
i = s.index('        items:\n', s.index(a)) + len('        items:\n')
s = s[:i] + line('compost', 150, 45) + line('watering_can', 1800, 540) + line('sprinkler', 4500, 1350) + s[i:]

dish_sell = {'spicy_stew': 900, 'garlic_rice': 780, 'blueberry_pie': 1050, 'rice_ball': 480, 'curry_rice': 1200, 'garlic_bread': 560,
             'blueberry_smoothie': 900, 'pepper_chicken': 1000, 'rice_porridge': 700, 'blueberry_pancake': 900}
dl = ''.join(f'          - {{material: "woodhaven:{k}", buy: 0, sell: {v}}}\n' for k, v in dish_sell.items())
anchor = '          - {material: "woodhaven:strawberry_cake", buy: 0, sell: 990}\n'
assert s.count(anchor) >= 2
s = s.replace(anchor, anchor + dl)

rec = {'spicy_stew': 4200, 'garlic_rice': 3600, 'blueberry_pie': 4800, 'rice_ball': 2400, 'curry_rice': 6000, 'garlic_bread': 2400,
       'blueberry_smoothie': 4200, 'pepper_chicken': 4800, 'rice_porridge': 3000, 'blueberry_pancake': 4200}
anchor = '          - {material: "woodhaven:recipe:strawberry_cake", buy: 7200, sell: 0}\n'
assert anchor in s
s = s.replace(anchor, anchor + ''.join(f'          - {{material: "woodhaven:recipe:{k}", buy: {v}, sell: 0}}\n' for k, v in rec.items()), 1)

a = '      - name: "요리 재료"\n'
assert a in s
s = s.replace(a, '      - name: "요리 도구"\n        icon: CAULDRON\n        items:\n' + line('cooking_pot', 6000, 1800) + a, 1)

# 나르가스 재료 분류: 앵무조개 껍데기 -> 바다 랜턴 (가격은 사용자가 정한 5배 기준에 맞춰 6000)
i = s.index('      - name: "나르가스 재료"')
j = s.index('NAUTILUS_SHELL', i)
k = s.index('\n', j)
ls = s.rfind('\n', 0, j) + 1
s = s[:ls] + '          - {material: "SEA_LANTERN", buy: 6000, sell: 360}' + s[k:]

open(p, 'wb').write(s.replace('\n', nl).encode('utf-8'))
print('patched')
