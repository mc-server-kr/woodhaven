package kr.woodhaven.core;

import java.util.List;

/** nargas_model.py 가 만든 파일 (직접 고치지 마세요). 물 보스 부위: 이름, 부모, 회전 중심(pivot), 모델을 가운데로 옮긴 양(shift). 부모가 앞에 온다 */
final class NargasParts {
    record P(String name, String parent, float[] pivot, float[] shift) {}

    static final List<P> ALL = List.of(
            new P("body", null, new float[]{8.0000f, 1.2500f, 8.0000f}, new float[]{-0.9000f, 1.7500f, 1.1250f}),
            new P("chest", "body", new float[]{8.0000f, 3.5000f, 8.0000f}, new float[]{0.0000f, 0.0500f, 0.0000f}),
            new P("head", "chest", new float[]{8.0000f, 9.0000f, 8.0000f}, new float[]{0.0000f, -1.0500f, -0.4750f}),
            new P("crown", "head", new float[]{8.0000f, 13.5000f, 8.0000f}, new float[]{-0.0030f, -6.7500f, 0.0249f}),
            new P("face", "head", new float[]{8.0000f, 9.0000f, 8.0000f}, new float[]{0.0000f, -2.8000f, 1.2000f}),
            new P("arm_r", "chest", new float[]{13.4000f, 8.0000f, 8.0000f}, new float[]{-5.8500f, 2.5000f, 2.1750f}),
            new P("trident", "arm_r", new float[]{13.5000f, 3.5000f, 3.7000f}, new float[]{-5.5000f, 6.9000f, 4.3000f}),
            new P("arm_l", "chest", new float[]{2.6000f, 8.0000f, 8.0000f}, new float[]{5.8500f, 2.5000f, 1.0500f}),
            new P("hand_l", "arm_l", new float[]{2.6000f, 3.5000f, 4.0000f}, new float[]{4.9250f, 4.4000f, 5.6750f}),
            new P("fin_1", "chest", new float[]{8.0000f, 5.0000f, 10.9000f}, new float[]{0.0000f, -1.7000f, -4.4750f}),
            new P("fin_1_on", "chest", new float[]{8.0000f, 5.0000f, 10.9000f}, new float[]{0.0000f, -1.7000f, -4.4750f}),
            new P("fin_2", "body", new float[]{8.0000f, -0.8000f, 10.8000f}, new float[]{0.0000f, 5.6000f, -4.0750f}),
            new P("tail_1", "body", new float[]{8.0000f, 1.0000f, 8.0000f}, new float[]{0.0000f, 10.3750f, -0.0500f}),
            new P("tail_2", "tail_1", new float[]{8.1333f, -5.7500f, 8.0000f}, new float[]{-0.1333f, 16.7462f, -1.3907f}),
            new P("fin_3", "tail_2", new float[]{8.0000f, -8.1410f, 11.0469f}, new float[]{0.0000f, 16.0181f, -4.6916f}),
            new P("tail_3", "tail_2", new float[]{8.4333f, -11.4984f, 11.3131f}, new float[]{-0.4333f, 21.3331f, -5.4596f}),
            new P("fin_4", "tail_3", new float[]{8.0000f, -11.8633f, 14.2443f}, new float[]{0.0000f, 18.2453f, -4.8012f}),
            new P("fin_4_on", "tail_3", new float[]{8.0000f, -11.8633f, 14.2443f}, new float[]{0.0000f, 18.2453f, -4.8012f}),
            new P("tail_4", "tail_3", new float[]{8.4667f, -14.4434f, 16.4228f}, new float[]{-0.5000f, 22.3934f, -11.3478f}),
            new P("fin_3_on", "tail_2", new float[]{8.0000f, -8.1410f, 11.0469f}, new float[]{0.0000f, 16.0181f, -4.6916f}),
            new P("fin_2_on", "body", new float[]{8.0000f, -0.8000f, 10.8000f}, new float[]{0.0000f, 5.6000f, -4.0750f})
    );

    private NargasParts() {
    }
}
