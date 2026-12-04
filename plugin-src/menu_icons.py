"""Shift+F 메뉴·숙련도 창에서 쓰는 마인크래프트 아이템풍 16x16 픽셀 아이콘 (build_pack.py 가 불러다 리소스팩에 넣는다).
menu_mockup.py 의 시안 아이콘을 실제 텍스처로 옮긴 것: 1픽셀 어두운 윤곽, 투명 배경.
"""
from PIL import Image

OUTLINE = (18, 12, 9, 255)
GOLD = (226, 184, 84, 255)


def c(rgb):
    return tuple(rgb) + (255,)


class Sprite:
    def __init__(self):
        self.px = {}

    def put(self, x, y, color):
        if 0 <= x < 16 and 0 <= y < 16:
            self.px[(x, y)] = color

    @staticmethod
    def rows(rows, pal):
        s = Sprite()
        for y, r in enumerate(rows):
            for x, ch in enumerate(r):
                if ch != ".":
                    s.put(x, y, c(pal[ch]))
        return s

    def image(self):
        img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        for (x, y) in self.px:  # 윤곽 먼저, 그 위에 본체
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if (nx, ny) not in self.px and 0 <= nx < 16 and 0 <= ny < 16:
                    img.putpixel((nx, ny), OUTLINE)
        for (x, y), col in self.px.items():
            img.putpixel((x, y), col)
        return img


def tree():
    return Sprite.rows([
        "", "....gGGGGg", "...gGGGGGGg", "..gGGGgGGGGg", "..GGGGGGGgGG", "..GgGGGGGGGG", "..GGGGGGGGgG",
        "...GGgGGGGg", "....gGGGGg", "......BB", "......Bb", "......BB", "......bB", ".....BBBB"],
        {"G": (88, 168, 84), "g": (52, 112, 56), "B": (128, 86, 48), "b": (88, 58, 32)})


def house():
    return Sprite.rows([
        "", "", "......RR", ".....RRRR", "....RRRRRR", "...RRRRRRRR", "..RRRRRRRRRR", ".rRRRRRRRRRRr",
        "..WWWWWWWWWW", "..WWYWDDWYWW", "..WWWWDDWWWW", "..WwWWDDWWwW", "..wwwwDDwwww"],
        {"R": (196, 76, 64), "r": (132, 46, 42), "W": (232, 214, 176), "w": (190, 170, 134),
         "Y": (118, 176, 226), "D": (112, 72, 42)})


def emerald():
    return Sprite.rows([
        "", "", "......eEEe", ".....eELLEe", "....eELLEEEe", "...eELLEEEEEe", "...eEEEEEEEEe", "...eEEEEEEEEe",
        "....eEEEEEEe", ".....eEEEEe", "......eEEe", ".......ee"],
        {"E": (64, 204, 104), "e": (26, 116, 56), "L": (176, 250, 196)})


def ingots():
    return Sprite.rows([
        "", "", "", "", "....LLLLLLLL", "...LYYYYYYYL", "..LYYYYYYYYL", "..OOOOOOOOOO", "..OYYYYYYYYo",
        "..OYYYYYYYYo", "..oooooooooo"],
        {"L": (255, 234, 148), "Y": (242, 192, 72), "O": (214, 150, 40), "o": (150, 100, 28)})


def bin_():
    s = Sprite()
    for x in range(3, 13):
        s.put(x, 3, c((206, 212, 226)))
        s.put(x, 4, c((170, 176, 192)))
    for x in range(6, 10):
        s.put(x, 2, c((104, 110, 126)))
    for y in range(5, 14):
        for x in range(4, 12):
            s.put(x, y, c((104, 110, 126)) if x in (6, 9) else c((150, 156, 172)))
    for x in range(4, 12):
        s.put(x, 13, c((70, 74, 90)))
    return s


def friends():
    s = Sprite()

    def head(x0, y0, hair, skin):
        pat = ["hhhhhhhh", "hhhhhhhh", "hKKKKKKh", "KWIKKIWK", "KKKKKKKK", "KKKmmKKK", "KKKKKKKK"]
        pal = {"h": hair, "K": skin, "W": (240, 240, 240), "I": (60, 80, 150), "m": (170, 100, 90)}
        for y, r in enumerate(pat):
            for x, ch in enumerate(r):
                s.put(x0 + x, y0 + y, c(pal[ch]))

    head(0, 5, (96, 64, 36), (214, 160, 120))
    head(8, 6, (200, 160, 60), (196, 140, 100))
    return s


def lever(on):
    """숙련도 창의 자동 발동 스위치: 켜짐(초록)/꺼짐(회색)"""
    s = Sprite()
    for x in range(3, 13):
        for y in range(10, 14):
            s.put(x, y, c((120, 124, 140)))
    col = c((88, 200, 96)) if on else c((190, 70, 64))
    if on:
        for i in range(6):
            s.put(8 + i // 2, 9 - i, col)
        s.put(10, 3, col)
    else:
        for i in range(6):
            s.put(7 - i // 2, 9 - i, col)
        s.put(5, 3, col)
    return s


def heartwood():
    """고목의 심재: 나무 단면의 나이테 (보스 재료 아이템)"""
    s = Sprite()
    cx, cy = 7.5, 7.5
    for y in range(16):
        for x in range(16):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if d > 6.6:
                continue
            ring = int(d)
            col = {0: (240, 200, 90), 1: (214, 160, 76), 2: (176, 120, 60), 3: (196, 140, 70), 4: (150, 98, 50), 5: (118, 76, 40), 6: (84, 54, 30)}[min(ring, 6)]
            s.put(x, y, c(col))
    for x, y in ((6, 5), (7, 5), (6, 6)):  # 반짝임
        s.put(x, y, c((255, 236, 150)))
    return s


def boss():
    """보스 버튼: 뿔 달린 고목 수호자의 얼굴"""
    return Sprite.rows([
        "", "..H........H", "..HH......HH", "...HH....HH", "..BBBBBBBBBB", ".BBBBBBBBBBBB", ".BBRRBBBBRRB",
        ".BBRRBBBBRRB", ".BBBBBbbBBBB", ".BBBBBbbBBBB", "..BBMMMMMMBB", "..BBMwMwMwBB", "...BBBBBBBB"],
        {"B": (112, 78, 44), "b": (72, 48, 28), "H": (214, 196, 150), "R": (232, 56, 40), "M": (40, 26, 18),
         "w": (236, 228, 204)})


def frost_crystal():
    """서리 결정: 푸른 얼음 결정"""
    return Sprite.rows([
        "", ".......L", "......LCL", "......LCc", ".....LCCcc", "....LCCCCcc", "...LCCCCCCc", "...LCCCCCCc",
        "....CCCCCcc", ".....CCCcc", ".....LCCc", "......Cc"],
        {"L": (232, 248, 255), "C": (140, 208, 244), "c": (72, 140, 210)})


def blank():
    """완전히 투명한 16x16: 이미지 메뉴의 클릭 칸에 넣는 아이템 모양 (이 버전은 아이템을 그림 위에 그려서, 보이지 않게 해야 한다)"""
    return Image.new("RGBA", (16, 16), (0, 0, 0, 0))


def build():
    return {
        "menu_blank": blank(), "boss_heartwood": heartwood().image(), "boss_frost_crystal": frost_crystal().image(),
        "menu_wild": tree().image(), "menu_home": house().image(), "menu_shop": emerald().image(),
        "menu_money": ingots().image(), "menu_boss": boss().image(), "menu_trash": bin_().image(), "menu_friends": friends().image(),
        "menu_auto_on": lever(True).image(), "menu_auto_off": lever(False).image(),
    }


if __name__ == "__main__":
    sheet = Image.new("RGBA", (len(build()) * 68, 68), (60, 44, 32, 255))
    for i, (name, img) in enumerate(build().items()):
        sheet.alpha_composite(img.resize((64, 64), Image.NEAREST), (i * 68 + 2, 2))
    sheet.save("menu_icons_preview.png")
    print("saved menu_icons_preview.png", list(build()))
