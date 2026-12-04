package kr.woodhaven.core;

import java.util.Map;

/** terrak_import.py 가 만든 파일 (직접 고치지 마세요). 테라크 FX 모델 이름 -> 게임 속 크기에 맞춘 기본 배율 (x, y, z: fx_manifest 의 suggested_display_scale).
 *  모델 id 는 woodhaven:terrak_fx_<이름>, 모델 바닥 가운데가 놓은 자리에 온다 */
final class TerrakFxParts {
    static final Map<String, float[]> SCALE = Map.ofEntries(
            Map.entry("stone_seed", new float[]{1.3714f, 1.5409f, 1.5947f}),
            Map.entry("boulder_a", new float[]{4.5070f, 5.7623f, 4.6021f}),
            Map.entry("boulder_b", new float[]{4.6021f, 5.7623f, 4.6021f}),
            Map.entry("boulder_c", new float[]{4.5070f, 5.7623f, 4.6021f}),
            Map.entry("gather_orbit", new float[]{3.3333f, 8.2262f, 3.3727f}),
            Map.entry("throw_trail", new float[]{4.6444f, 33.6842f, 3.4783f}),
            Map.entry("impact_mark", new float[]{3.9469f, 3.2000f, 3.9469f}),
            Map.entry("impact_ring", new float[]{5.2311f, 2.9630f, 5.2311f}),
            Map.entry("impact_shards", new float[]{6.8585f, 7.4977f, 4.5044f}),
            Map.entry("rubble_heap", new float[]{4.7776f, 4.8445f, 4.7132f}),
            Map.entry("platform_mark", new float[]{4.5436f, 2.9091f, 4.5436f}),
            Map.entry("platform_shell", new float[]{4.2586f, 4.2440f, 4.3922f}),
            Map.entry("platform_rise_dust", new float[]{5.8658f, 8.3117f, 5.8658f}),
            Map.entry("sandstorm_sector", new float[]{6.0264f, 12.3314f, 6.9431f}),
            Map.entry("sandstorm_ring", new float[]{6.7891f, 9.6970f, 6.7891f}),
            Map.entry("safe_platform_rim", new float[]{4.5436f, 3.2000f, 4.5436f}),
            Map.entry("core_exposure_halo", new float[]{2.5263f, 2.5737f, 6.4000f}),
            Map.entry("core_hit_spark", new float[]{3.2338f, 3.0655f, 20.0000f}),
            Map.entry("core_reseal_dust", new float[]{3.7662f, 6.2419f, 3.8049f}),
            Map.entry("sweep_mark", new float[]{7.0582f, 2.9091f, 16.7194f}),
            Map.entry("sweep_dust", new float[]{7.0071f, 21.8182f, 16.4134f}),
            Map.entry("quake_mark", new float[]{7.3185f, 3.2000f, 7.3185f}),
            Map.entry("quake_wave", new float[]{7.2412f, 14.7692f, 7.2412f}),
            Map.entry("ceiling_slab", new float[]{6.0377f, 13.9130f, 6.0377f}),
            Map.entry("ceiling_mark", new float[]{4.5436f, 2.9091f, 4.5436f}),
            Map.entry("sand_channel", new float[]{7.5294f, 14.8148f, 6.2745f}),
            Map.entry("seal_sun", new float[]{3.2000f, 3.2653f, 13.7143f}),
            Map.entry("quicksand_pit", new float[]{1f, 1f, 1f}),
            Map.entry("sun_beam", new float[]{1f, 1f, 1f}),
            Map.entry("prison_shell", new float[]{1f, 1f, 1f}),
            Map.entry("sandling", new float[]{1f, 1f, 1f}),
            Map.entry("statue_eyes", new float[]{1f, 1f, 1f}),
            Map.entry("sun_mirror", new float[]{1f, 1f, 1f})
    );

    /** 모델을 아이템 가운데로 덜 옮긴 양(모델 픽셀 x, z): 변환 이동으로 되돌린다 (대부분 0) */
    static final Map<String, float[]> OFFSET = Map.ofEntries(
            Map.entry("stone_seed", new float[]{0.0000f, 0.0000f}),
            Map.entry("boulder_a", new float[]{0.0000f, 0.0000f}),
            Map.entry("boulder_b", new float[]{0.0000f, 0.0000f}),
            Map.entry("boulder_c", new float[]{0.0000f, 0.0000f}),
            Map.entry("gather_orbit", new float[]{0.0000f, 0.0000f}),
            Map.entry("throw_trail", new float[]{0.0000f, 0.0000f}),
            Map.entry("impact_mark", new float[]{0.0000f, 0.0000f}),
            Map.entry("impact_ring", new float[]{0.0000f, 0.0000f}),
            Map.entry("impact_shards", new float[]{0.0000f, 0.0000f}),
            Map.entry("rubble_heap", new float[]{0.0000f, 0.0000f}),
            Map.entry("platform_mark", new float[]{0.0000f, 0.0000f}),
            Map.entry("platform_shell", new float[]{0.0000f, 0.0000f}),
            Map.entry("platform_rise_dust", new float[]{0.0000f, 0.0000f}),
            Map.entry("sandstorm_sector", new float[]{0.0000f, 0.0000f}),
            Map.entry("sandstorm_ring", new float[]{0.0000f, 0.0000f}),
            Map.entry("safe_platform_rim", new float[]{0.0000f, 0.0000f}),
            Map.entry("core_exposure_halo", new float[]{0.0000f, 0.0000f}),
            Map.entry("core_hit_spark", new float[]{0.0000f, 0.0000f}),
            Map.entry("core_reseal_dust", new float[]{0.0000f, 0.0000f}),
            Map.entry("sweep_mark", new float[]{0.0000f, 0.0000f}),
            Map.entry("sweep_dust", new float[]{0.0000f, 0.0000f}),
            Map.entry("quake_mark", new float[]{0.0000f, 0.0000f}),
            Map.entry("quake_wave", new float[]{0.0000f, 0.0000f}),
            Map.entry("ceiling_slab", new float[]{0.0000f, 0.0000f}),
            Map.entry("ceiling_mark", new float[]{0.0000f, 0.0000f}),
            Map.entry("sand_channel", new float[]{0.0000f, 0.8500f}),
            Map.entry("seal_sun", new float[]{0.0000f, 0.0000f})
    );

    private TerrakFxParts() {
    }
}
