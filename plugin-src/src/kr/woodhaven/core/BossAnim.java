package kr.woodhaven.core;

import org.bukkit.Location;

/** 보스 3D 모델이 지켜야 하는 연출 호출 모음 (BossModel: 고목·서리·마녀, IgnisModel: 불 보스) */
interface BossAnim {
    void update(Location feet);

    void cast(int ticks);

    void windup(int ticks);

    void remove();

    default String debug() {
        return "";
    }

    default void tailSweep(int ticks) {
    }

    default void stomp(int ticks) {
    }

    default void roar(int ticks) {
    }
}
