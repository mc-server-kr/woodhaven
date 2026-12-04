package kr.woodhaven.core;

import org.bukkit.Material;

/**
 * 숙련도 종류. 레벨은 1~50.
 *
 * 생활 도구(도끼·곡괭이·괭이·삽·낚싯대): Lv.1~30 은 쓰는 기능이 열리고 수치가 좋아지는 구간(30에서 멈춤),
 * Lv.31~50 은 특화와 꾸미기 구간이다 (수치는 더 오르지 않는다).
 *   Lv.1  기본 수동 스킬 (Shift+우클릭)
 *   Lv.10 범위·처리량 한 단계 (괭이·삽 5x5)
 *   Lv.20 도구별 편의 (스킬로 얻은 것이 바로 인벤토리로, 낚시는 입질 알림)
 *   Lv.30 자동 발동을 켜고 끌 수 있다 (도끼·곡괭이·삽·낚싯대, 기본은 꺼짐)
 *   Lv.40 특화 선택 (지속형 / 신속형)
 *   Lv.50 칭호와 도구 이름 색
 * 전투·사냥은 도구가 아니라 몬스터·동물로 오르고 예전 방식(Lv.50 까지 선형 + 만렙 특전)을 그대로 쓴다.
 */
enum SkillType {
    AXE("도끼", "통나무 쓰러뜨리기", 90, 20, 10, "칭호 '도끼 달인'과 도끼 이름 색"),
    PICKAXE("곡괭이", "광맥 캐기", 90, 20, 10, "칭호 '곡괭이 달인'과 곡괭이 이름 색, 곡괭이를 들면 성급함 8"),
    HOE("괭이", "풍년", 60, 10, 5, "칭호 '괭이 달인'과 괭이 이름 색"),
    SHOVEL("삽", "땅 고르기", 90, 20, 10, "칭호 '삽 달인'과 삽 이름 색"),
    FISHING("낚싯대", "대어의 시간", 120, 45, 30, "칭호 '낚시 달인'과 낚싯대 이름 색"),
    COMBAT("전투", "무기 스킬", 1, 0.5, 0.4, "무기 스킬 위력 x2.5, 쿨타임 40%"),
    HUNTING("사냥", "매의 눈", 90, 30, 20, "화살 3발 + 유도, 총은 관통 +2·피해 x1.5");

    static final int MAX_LEVEL = 50;
    /** 생활 도구의 레벨 구간 */
    static final int UPGRADE_LEVEL = 10, CONVENIENCE_LEVEL = 20, AUTO_LEVEL = 30, SPEC_LEVEL = 40, COSMETIC_LEVEL = 50;

    final String tool;
    final String skill;
    /** 만렙 특전 설명 (생활 도구는 꾸미기) */
    final String mastery;
    /** 쿨타임(초). 전투는 무기마다 다른 기본 쿨타임에 곱하는 배율. 생활 도구는 cd1 → cd49(=Lv.30 이후 값) */
    private final double cd1, cd49, cdMax;

    SkillType(String tool, String skill, double cd1, double cd49, double cdMax, String mastery) {
        this.tool = tool;
        this.skill = skill;
        this.cd1 = cd1;
        this.cd49 = cd49;
        this.cdMax = cdMax;
        this.mastery = mastery;
    }

    static SkillType ofTool(Material m) {
        String n = m.name();
        if (n.endsWith("_PICKAXE")) return PICKAXE;
        if (n.endsWith("_AXE")) return AXE;
        if (n.endsWith("_HOE")) return HOE;
        if (n.endsWith("_SHOVEL")) return SHOVEL;
        if (m == Material.FISHING_ROD) return FISHING;
        return null;
    }

    /** 도구로 오르는 생활 숙련도인가 (전투·사냥 제외) */
    boolean life() {
        return this != COMBAT && this != HUNTING;
    }

    /** Lv.30 에 자동 발동을 켜고 끌 수 있는 도구 (괭이는 직접 쓰는 수확 스킬이라 제외) */
    boolean autoCapable() {
        return this == AXE || this == PICKAXE || this == SHOVEL || this == FISHING;
    }

    static boolean maxed(int level) {
        return level >= MAX_LEVEL;
    }

    /** 레벨 1 → 49 선형, 만렙은 atMax (전투·사냥용) */
    static double scale(int level, double at1, double at49, double atMax) {
        if (maxed(level)) return atMax;
        double t = (Math.max(1, level) - 1) / (double) (MAX_LEVEL - 2);
        return at1 + (at49 - at1) * t;
    }

    /** 생활 도구: 레벨 1 → 30 선형, 30 이후는 그대로 */
    static double lifeScale(int level, double at1, double at30) {
        double t = Math.min(1.0, (Math.max(1, level) - 1) / (double) (AUTO_LEVEL - 1));
        return at1 + (at30 - at1) * t;
    }

    long cooldownMs(int level) {
        return Math.round((life() ? lifeScale(level, cd1, cd49) : scale(level, cd1, cd49, cdMax)) * 1000);
    }

    /** 전투: 무기 스킬 쿨타임 배율 */
    double cooldownMult(int level) {
        return scale(level, cd1, cd49, cdMax);
    }

    /** 전투: 무기 스킬 위력(피해·지속) 배율 */
    static double power(int level) {
        return scale(level, 1.0, 2.0, 2.5);
    }

    static final int AXE_FELL_MAX = 3000;

    /** 도끼/곡괭이: 한 광맥·나무에서 캐는 최대 블록 수 (기존 표보다 작게 시작: 도끼 12 → 48, 곡괭이 4 → 24) */
    int maxBlocks(int level) {
        if (this == AXE) return AXE_FELL_MAX; // 도끼: 한 그루는 항상 끝까지 (사실상 제한 없음, 이어진 숲이 통째로 무너지는 것만 막는 안전 한도)
        return (int) Math.round(lifeScale(level, 4, 24));
    }

    /** 괭이: 수확 반경 (Lv.1 3x3, Lv.10 부터 5x5. 더 넓히지 않는다) */
    int radius(int level) {
        return level >= UPGRADE_LEVEL ? 2 : 1;
    }

    /** 삽: 파는 반지름 (Lv.1 3x3, Lv.10 부터 5x5). 수평 한 층만 판다 */
    static int digRadius(int level) {
        return level >= UPGRADE_LEVEL ? 2 : 1;
    }

    /** 액티브 스킬 지속 시간(초): 켜 두면 이 시간 동안 계속 발동 */
    int durationSec(int level) {
        return (int) Math.round(switch (this) {
            case AXE, PICKAXE -> lifeScale(level, 10, 40);
            case HOE -> lifeScale(level, 5, 20);
            case SHOVEL -> lifeScale(level, 5, 30);
            case FISHING -> lifeScale(level, 15, 60);
            default -> scale(level, 8, 25, 30); // 사냥
        });
    }

    /** 패시브: 추가 드롭(낚시는 한 마리 더) 확률 */
    double passiveChance(int level) {
        return this == FISHING ? level * 0.012 : level * 0.01;
    }

    /** 레벨별 보상 목록 (숙련도 창에 표시). 인덱스 = {10,20,30,40,50} 구간 */
    String[] perks() {
        return switch (this) {
            case AXE -> new String[]{"Lv.1  Shift+우클릭: 베는 나무를 통째로 쓰러뜨림",
                    "Lv.10 (한 그루는 레벨과 상관없이 끝까지 쓰러짐)", "Lv.20 스킬로 벤 나무의 원목이 바로 인벤토리로",
                    "Lv.30 자동 발동을 켜고 끌 수 있음", "Lv.40 특화 선택 (지속형 / 신속형)", "Lv.50 칭호와 도끼 이름 색"};
            case PICKAXE -> new String[]{"Lv.1  Shift+우클릭: 캐는 광맥을 통째로 캠",
                    "Lv.10 한 번에 캐는 광맥이 커짐", "Lv.20 스킬로 캔 광석이 바로 인벤토리로",
                    "Lv.30 자동 발동을 켜고 끌 수 있음", "Lv.40 특화 선택 (지속형 / 신속형)", "Lv.50 칭호와 곡괭이 이름 색"};
            case HOE -> new String[]{"Lv.1  Shift+우클릭: 켜 두면 주변 3x3 작물을 자동 수확·재파종",
                    "Lv.10 범위가 5x5로 넓어짐", "Lv.20 스킬로 수확한 작물이 바로 인벤토리로",
                    "Lv.30 (괭이는 직접 쓰는 스킬이라 자동 발동 없음)", "Lv.40 특화 선택 (지속형 / 신속형)", "Lv.50 칭호와 괭이 이름 색"};
            case SHOVEL -> new String[]{"Lv.1  Shift+우클릭: 켜 두면 수평 3x3을 한 번에 팜",
                    "Lv.10 5x5로 넓어짐", "Lv.20 스킬로 판 흙·모래가 바로 인벤토리로",
                    "Lv.30 자동 발동을 켜고 끌 수 있음", "Lv.40 특화 선택 (지속형 / 신속형)", "Lv.50 칭호와 삽 이름 색"};
            case FISHING -> new String[]{"Lv.1  Shift+우클릭: 입질이 빨라지고 가끔 두 마리",
                    "Lv.10 지속 시간이 더 길어짐", "Lv.20 입질 알림 (화면 문구와 소리)",
                    "Lv.30 자동 발동을 켜고 끌 수 있음", "Lv.40 특화 선택 (지속형 / 신속형)", "Lv.50 칭호와 낚싯대 이름 색"};
            default -> new String[]{};
        };
    }

    String describe(int level) {
        String s = switch (this) {
            case AXE -> durationSec(level) + "초 지속, 나무 한 그루를 끝까지";
            case PICKAXE -> durationSec(level) + "초 지속, 광맥당 최대 " + maxBlocks(level) + "블록";
            case HOE -> durationSec(level) + "초 지속, 주변 " + (radius(level) * 2 + 1) + "x" + (radius(level) * 2 + 1) + " 자동 수확";
            case SHOVEL -> durationSec(level) + "초 지속, 수평 " + (digRadius(level) * 2 + 1) + "x" + (digRadius(level) * 2 + 1);
            case FISHING, HUNTING -> durationSec(level) + "초 지속";
            case COMBAT -> String.format("위력 x%.2f", power(level));
        };
        s += this == COMBAT ? String.format(", 쿨타임 %d%%", Math.round(cooldownMult(level) * 100))
                : ", 쿨타임 " + cooldownMs(level) / 1000 + "초";
        return maxed(level) ? s + " (만렙: " + mastery + ")" : s;
    }

    /** level → level+1 에 필요한 경험치 (누적: Lv10 약 900, Lv20 약 5천, Lv30 약 1만4천, Lv50 약 5만5천). 기존 경험치·레벨은 그대로 이어진다 */
    static double need(int level) {
        return 50 + 4 * Math.pow(level - 1, 1.7);
    }

    static int levelOf(double xp) {
        int level = 1;
        while (level < MAX_LEVEL && xp >= need(level)) {
            xp -= need(level);
            level++;
        }
        return level;
    }

    /** 현재 레벨 안에서 쌓인 경험치 */
    static double progress(double xp) {
        int level = 1;
        while (level < MAX_LEVEL && xp >= need(level)) {
            xp -= need(level);
            level++;
        }
        return xp;
    }
}
