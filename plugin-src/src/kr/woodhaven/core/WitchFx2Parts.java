package kr.woodhaven.core;

import java.util.Map;

/** witch_fx2.py 가 만든 파일 (직접 고치지 마세요). 마녀 이펙트 모델을 표시 위치로 모으면서 옮긴 양(모델 단위: x, z) */
final class WitchFx2Parts {
    static final Map<String, float[]> OFFSET = Map.ofEntries(
            Map.entry("barrier_collapse", new float[]{0.0f, 0.0f}),
            Map.entry("barrier_grid_segment", new float[]{0.0f, 12.0f}),
            Map.entry("bottle_shards", new float[]{0.0f, 0.0f}),
            Map.entry("chain_break", new float[]{0.55f, 0.0f}),
            Map.entry("chain_emitter", new float[]{0.0f, 0.0f}),
            Map.entry("chain_ground_impact", new float[]{0.0f, 0.0f}),
            Map.entry("chain_hit", new float[]{-0.5f, 1.0f}),
            Map.entry("chain_segment", new float[]{0.0f, 12.0f}),
            Map.entry("chain_warning", new float[]{0.0f, 11.7f}),
            Map.entry("crescent_blade", new float[]{-2.6002f, 0.0f}),
            Map.entry("crescent_dissolve", new float[]{0.0f, 0.0f}),
            Map.entry("crescent_hit", new float[]{-0.5f, 1.0f}),
            Map.entry("crescent_trail", new float[]{0.0f, -8.0f}),
            Map.entry("crescent_warning", new float[]{0.0f, 12.0f}),
            Map.entry("falling_star", new float[]{0.0f, 0.0f}),
            Map.entry("moonfall_afterglow", new float[]{0.0f, 0.0f}),
            Map.entry("moonfall_column", new float[]{0.0f, 0.0f}),
            Map.entry("moonfall_debris", new float[]{0.0f, 0.0f}),
            Map.entry("moonfall_impact", new float[]{0.0f, 0.0f}),
            Map.entry("moonfall_mark", new float[]{0.0f, 0.0f}),
            Map.entry("poison_cloud_a", new float[]{0.0f, 0.0f}),
            Map.entry("poison_cloud_b", new float[]{0.0f, 0.0f}),
            Map.entry("poison_cloud_c", new float[]{0.0f, 0.0f}),
            Map.entry("poison_residue", new float[]{0.0f, 0.0f}),
            Map.entry("poison_splash", new float[]{0.0f, 0.0f}),
            Map.entry("potion_bottle", new float[]{0.0f, -0.05f}),
            Map.entry("safe_circle", new float[]{0.0f, 0.0f}),
            Map.entry("seal_broken", new float[]{0.0f, 0.0f}),
            Map.entry("seal_hit", new float[]{0.0f, 0.0f}),
            Map.entry("seal_stone", new float[]{0.0f, -0.07f}),
            Map.entry("star_crater", new float[]{0.0f, 0.0f}),
            Map.entry("star_fragments", new float[]{0.0f, 0.0f}),
            Map.entry("star_impact", new float[]{0.0f, 0.0f}),
            Map.entry("star_mark", new float[]{0.0f, 0.0f}),
            Map.entry("star_tail", new float[]{0.1825f, 0.0f}),
            Map.entry("vulnerability_aura", new float[]{0.0f, 0.0f})
    );

    private WitchFx2Parts() {
    }
}
