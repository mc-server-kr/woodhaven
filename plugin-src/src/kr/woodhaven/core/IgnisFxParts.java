package kr.woodhaven.core;

import java.util.Map;

/** ignis_fx.py 가 만든 파일 (직접 고치지 마세요). 이펙트 모델을 표시 위치로 모으면서 옮긴 양(모델 단위: x, z) */
final class IgnisFxParts {
    static final Map<String, float[]> OFFSET = Map.ofEntries(
            Map.entry("fireball", new float[]{0.0f, -5.028f}),
            Map.entry("flame_pellet", new float[]{0.0f, -3.2675f}),
            Map.entry("eruption_mark", new float[]{0.0f, 0.0f}),
            Map.entry("lava_pool", new float[]{0.0f, 0.0f}),
            Map.entry("fire_pillars", new float[]{0.0f, 0.0f}),
            Map.entry("marker_ring", new float[]{0.0f, 0.0f}),
            Map.entry("meteor_a", new float[]{0.0f, -0.25f}),
            Map.entry("meteor_b", new float[]{0.0f, -0.125f}),
            Map.entry("meteor_c", new float[]{0.0f, 0.0f})
    );

    private IgnisFxParts() {
    }
}
