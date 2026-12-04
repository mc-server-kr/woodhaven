package kr.woodhaven.core;

import java.util.List;
import java.util.Map;

/** animal_models.py 가 만든 파일 (직접 고치지 마세요). 동물 모델 부위: 이름, 부모, 회전 중심(모델 픽셀, 발바닥 y=0), 회전 축. 부모가 앞에 온다 */
final class AnimalParts {
    record P(String name, String parent, float[] pivot, char axis) {}

    static final Map<String, List<P>> ALL = Map.of(
            "deer", List.of(
                    new P("body", null, new float[]{8f, 17f, 8f}, 'x'),
                    new P("neck", "body", new float[]{8f, 19f, 1f}, 'x'),
                    new P("head", "neck", new float[]{8f, 26f, -2f}, 'x'),
                    new P("leg_fl", "body", new float[]{5.5f, 13f, 1f}, 'x'),
                    new P("leg_fr", "body", new float[]{10.5f, 13f, 1f}, 'x'),
                    new P("leg_bl", "body", new float[]{5.5f, 13f, 15f}, 'x'),
                    new P("leg_br", "body", new float[]{10.5f, 13f, 15f}, 'x')),
            "boar", List.of(
                    new P("body", null, new float[]{8f, 11f, 8f}, 'x'),
                    new P("head", "body", new float[]{8f, 11f, 0f}, 'x'),
                    new P("leg_fl", "body", new float[]{5f, 6f, 2f}, 'x'),
                    new P("leg_fr", "body", new float[]{11f, 6f, 2f}, 'x'),
                    new P("leg_bl", "body", new float[]{5f, 6f, 14f}, 'x'),
                    new P("leg_br", "body", new float[]{11f, 6f, 14f}, 'x')),
            "wolf", List.of(
                    new P("body", null, new float[]{8f, 13f, 7f}, 'x'),
                    new P("head", "body", new float[]{8f, 15f, -2.5f}, 'x'),
                    new P("tail", "body", new float[]{8f, 15f, 15.8f}, 'x'),
                    new P("leg_fl", "body", new float[]{6.4f, 12f, 1.5f}, 'x'),
                    new P("leg_fr", "body", new float[]{9.6f, 12f, 1.5f}, 'x'),
                    new P("leg_bl", "body", new float[]{6.4f, 12.5f, 14f}, 'x'),
                    new P("leg_br", "body", new float[]{9.6f, 12.5f, 14f}, 'x')),
            "eagle", List.of(
                    new P("body", null, new float[]{8f, 8f, 4f}, 'x'),
                    new P("head", "body", new float[]{8f, 10f, -2f}, 'x'),
                    new P("wing_l", "body", new float[]{5.5f, 10f, 3f}, 'z'),
                    new P("wing_r", "body", new float[]{10.5f, 10f, 3f}, 'z')),
            "shark", List.of(
                    new P("body", null, new float[]{8f, 8f, 2f}, 'y'),
                    new P("head", "body", new float[]{8f, 8f, -6f}, 'y'),
                    new P("tail", "body", new float[]{8f, 8f, 10f}, 'y'),
                    new P("tail_fin", "tail", new float[]{8f, 8f, 17f}, 'y'))
    );

    private AnimalParts() {
    }
}
