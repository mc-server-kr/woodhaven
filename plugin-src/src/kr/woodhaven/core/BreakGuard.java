package kr.woodhaven.core;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 스킬·인챈트·램프가 대신 부수는 블록(Player#breakBlock)이 다시 다른 연쇄 파괴를 일으키지 않도록 함께 쓰는 표시.
 * 이 집합에 들어 있는 플레이어의 블록 파괴는 '추가 파괴'로 보고 어떤 연쇄 효과도 시작하지 않는다.
 */
final class BreakGuard {
    static final Set<UUID> ACTIVE = new HashSet<>();
    /** 숙련도 Lv.20 편의: 스킬이 대신 캐는 동안 그 드롭을 바로 인벤토리로 받는 플레이어 (자석과 같은 처리) */
    static final Set<UUID> PICKUP = new HashSet<>();

    private BreakGuard() {
    }
}
