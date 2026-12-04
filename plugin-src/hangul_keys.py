"""한글 ↔ 두벌식 자판 변환. 한/영 전환을 깜빡하고 친 명령어를 받아 주는 별칭을 만든다.

to_keys("상점") == "tkdwja"   (한글 명령어를 영어 상태로 쳤을 때)
to_hangul("home") == "ㅗㅐㅡㄷ"  (영어 명령어를 한글 상태로 쳤을 때)
실행: python hangul_keys.py → plugin.yml 별칭, 서버 commands.yml 별칭 출력
"""
CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
JUNG = ["ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅘ", "ㅙ", "ㅚ", "ㅛ", "ㅜ", "ㅝ", "ㅞ", "ㅟ", "ㅠ", "ㅡ", "ㅢ", "ㅣ"]
JONG = ["", "ㄱ", "ㄲ", "ㄳ", "ㄴ", "ㄵ", "ㄶ", "ㄷ", "ㄹ", "ㄺ", "ㄻ", "ㄼ", "ㄽ", "ㄾ", "ㄿ", "ㅀ", "ㅁ", "ㅂ", "ㅄ", "ㅅ",
        "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"]
KEY = {"ㅂ": "q", "ㅈ": "w", "ㄷ": "e", "ㄱ": "r", "ㅅ": "t", "ㅛ": "y", "ㅕ": "u", "ㅑ": "i", "ㅐ": "o", "ㅔ": "p",
       "ㅁ": "a", "ㄴ": "s", "ㅇ": "d", "ㄹ": "f", "ㅎ": "g", "ㅗ": "h", "ㅓ": "j", "ㅏ": "k", "ㅣ": "l",
       "ㅋ": "z", "ㅌ": "x", "ㅊ": "c", "ㅍ": "v", "ㅠ": "b", "ㅜ": "n", "ㅡ": "m",
       "ㅃ": "Q", "ㅉ": "W", "ㄸ": "E", "ㄲ": "R", "ㅆ": "T", "ㅒ": "O", "ㅖ": "P"}
# 겹모음·겹받침은 두 글쇠
SPLIT = {"ㅘ": "ㅗㅏ", "ㅙ": "ㅗㅐ", "ㅚ": "ㅗㅣ", "ㅝ": "ㅜㅓ", "ㅞ": "ㅜㅔ", "ㅟ": "ㅜㅣ", "ㅢ": "ㅡㅣ",
         "ㄳ": "ㄱㅅ", "ㄵ": "ㄴㅈ", "ㄶ": "ㄴㅎ", "ㄺ": "ㄹㄱ", "ㄻ": "ㄹㅁ", "ㄼ": "ㄹㅂ", "ㄽ": "ㄹㅅ", "ㄾ": "ㄹㅌ",
         "ㄿ": "ㄹㅍ", "ㅀ": "ㄹㅎ", "ㅄ": "ㅂㅅ"}


def _jamo_keys(j):
    return "".join(KEY[x] for x in SPLIT.get(j, j))


def to_keys(text):
    out = []
    for ch in text:
        c = ord(ch) - 0xAC00
        if 0 <= c < 11172:
            out.append(_jamo_keys(CHO[c // 588]) + _jamo_keys(JUNG[(c % 588) // 28]) + _jamo_keys(JONG[c % 28]))
        else:
            out.append(_jamo_keys(ch) if ch in KEY or ch in SPLIT else ch)
    return "".join(out)


# ---- 영어 글쇠 → 한글 (두벌식 입력기 흉내)
REV = {v: k for k, v in KEY.items()}
VOWELS = set("ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ")
JOIN = {v: k for k, v in SPLIT.items()}


def _compose(cho, jung, jong=""):
    return chr(0xAC00 + CHO.index(cho) * 588 + JUNG.index(jung) * 28 + JONG.index(jong))


def to_hangul(keys):
    jamo = [REV.get(k, REV.get(k.lower(), k)) for k in keys]
    out, i = [], 0
    while i < len(jamo):
        j = jamo[i]
        if j in VOWELS or j not in CHO:  # 초성 없는 모음, 또는 한글 아님
            if j in VOWELS and i + 1 < len(jamo) and (j + jamo[i + 1]) in JOIN:
                out.append(JOIN[j + jamo[i + 1]])
                i += 2
            else:
                out.append(j)
                i += 1
            continue
        # 초성 + 중성 (+ 겹모음) (+ 받침, 다음이 모음이 아닐 때만)
        if i + 1 >= len(jamo) or jamo[i + 1] not in VOWELS:
            out.append(j)
            i += 1
            continue
        cho, jung = j, jamo[i + 1]
        i += 2
        if i < len(jamo) and (jung + jamo[i]) in JOIN:
            jung = JOIN[jung + jamo[i]]
            i += 1
        jong = ""
        if i < len(jamo) and jamo[i] in JONG and jamo[i] not in VOWELS and jamo[i] != "":
            nxt_vowel = i + 1 < len(jamo) and jamo[i + 1] in VOWELS
            if not nxt_vowel:
                jong = jamo[i]
                i += 1
                if i < len(jamo) and (jong + jamo[i]) in JOIN and JOIN[jong + jamo[i]] in JONG:
                    if not (i + 1 < len(jamo) and jamo[i + 1] in VOWELS):
                        jong = JOIN[jong + jamo[i]]
                        i += 1
        out.append(_compose(cho, jung, jong))
    return "".join(out)


if __name__ == "__main__":
    for k in ["상점", "야생", "숙련도"]:
        print(k, "->", to_keys(k))
    for e in ["home", "sethome", "delhome", "tpa", "tpahere", "tpaccept", "tpdeny", "tpacancel", "bal", "balance",
              "baltop", "pay", "skills", "spawn", "msg", "r"]:
        print(e, "->", to_hangul(e))
