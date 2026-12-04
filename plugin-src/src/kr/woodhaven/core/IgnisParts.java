package kr.woodhaven.core;

import java.util.List;

/** ignis_model.py 가 만든 파일 (직접 고치지 마세요). 불 보스 부위: 이름, 부모, 회전 중심(pivot), 모델을 -16..32 안으로 옮긴 양(shift) */
final class IgnisParts {
    record P(String name, String parent, float[] pivot, float[] shift) {}

    static final List<P> ALL = List.of(
            new P("torso", null, new float[]{8.0000f, -1.0000f, 8.0000f}, new float[]{0.0000f, 8.0200f, -3.7950f}),
            new P("pelvis", "torso", new float[]{8.0000f, -1.0000f, -3.0000f}, new float[]{0.0000f, 7.7025f, 12.0000f}),
            new P("hindleg_thigh_r", "pelvis", new float[]{1.6000f, -0.4000f, -4.3000f}, new float[]{8.4700f, 11.3900f, 11.9000f}),
            new P("hindleg_shin_r", "hindleg_thigh_r", new float[]{-2.0000f, -8.7500f, -8.8000f}, new float[]{10.4900f, 18.4000f, 15.7500f}),
            new P("hindleg_foot_r", "hindleg_shin_r", new float[]{-2.7000f, -14.0000f, -4.8000f}, new float[]{10.7200f, 22.8400f, 11.2325f}),
            new P("hindleg_thigh_l", "pelvis", new float[]{14.4000f, -0.4000f, -4.3000f}, new float[]{-8.4700f, 11.3900f, 11.9000f}),
            new P("hindleg_shin_l", "hindleg_thigh_l", new float[]{18.0000f, -8.7500f, -8.8000f}, new float[]{-10.4900f, 18.4000f, 15.7500f}),
            new P("hindleg_foot_l", "hindleg_shin_l", new float[]{18.7000f, -14.0000f, -4.8000f}, new float[]{-10.7200f, 22.8400f, 11.2325f}),
            new P("tail_1", "pelvis", new float[]{8.0000f, -1.0000f, -8.0000f}, new float[]{0.0000f, 8.3790f, 18.6750f}),
            new P("tail_2", "tail_1", new float[]{8.0000f, -2.4000f, -13.3500f}, new float[]{0.0000f, 10.3113f, 24.1750f}),
            new P("tail_3", "tail_2", new float[]{8.0000f, -4.6000f, -19.0000f}, new float[]{0.0000f, 12.7836f, 29.8750f}),
            new P("tail_4", "tail_3", new float[]{8.0000f, -7.0800f, -24.7500f}, new float[]{0.0000f, 15.0159f, 35.5500f}),
            new P("tail_5", "tail_4", new float[]{8.0000f, -8.8000f, -30.3500f}, new float[]{0.0000f, 16.3082f, 40.9250f}),
            new P("tail_6", "tail_5", new float[]{8.0000f, -9.4000f, -35.5000f}, new float[]{0.0000f, 16.5805f, 46.1000f}),
            new P("tail_7", "tail_6", new float[]{8.0000f, -9.0800f, -40.7000f}, new float[]{0.0000f, 15.9628f, 51.2000f}),
            new P("tail_8", "tail_7", new float[]{8.0000f, -7.9000f, -45.7000f}, new float[]{0.0000f, 14.9551f, 55.8500f}),
            new P("neck_1", "torso", new float[]{8.0000f, 2.0000f, 19.5000f}, new float[]{0.0000f, 2.1300f, -16.9000f}),
            new P("neck_2", "neck_1", new float[]{8.0000f, 8.0000f, 29.0000f}, new float[]{0.0000f, -1.1700f, -24.2500f}),
            new P("neck_3", "neck_2", new float[]{8.0000f, 8.5000f, 36.5000f}, new float[]{0.0000f, 0.8862f, -31.0000f}),
            new P("head", "neck_3", new float[]{8.0000f, 4.0000f, 43.0000f}, new float[]{0.0000f, 3.5150f, -38.3225f}),
            new P("jaw", "head", new float[]{8.0000f, 2.0000f, 44.3000f}, new float[]{0.0000f, 7.3375f, -41.8375f}),
            new P("foreleg_upper_r", "torso", new float[]{1.6000f, 0.0000f, 17.0000f}, new float[]{7.6975f, 11.5700f, -9.6150f}),
            new P("foreleg_lower_r", "foreleg_upper_r", new float[]{-1.0000f, -8.7000f, 20.7000f}, new float[]{9.7300f, 18.9100f, -14.2850f}),
            new P("foreleg_claw_r", "foreleg_lower_r", new float[]{-2.2000f, -14.0000f, 24.6000f}, new float[]{10.2000f, 22.7300f, -17.9425f}),
            new P("wing_arm_r", "torso", new float[]{1.2500f, 3.2000f, 13.1000f}, new float[]{11.9260f, -0.7050f, -2.0000f}),
            new P("wing_forearm_r", "wing_arm_r", new float[]{-9.8000f, 9.0000f, 7.0000f}, new float[]{26.8378f, -10.1125f, -1.5250f}),
            new P("wing_finger_1_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{52.7355f, -7.5412f, 4.2175f}),
            new P("wing_finger_2_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{46.8615f, -8.1082f, 11.0175f}),
            new P("wing_finger_3_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{39.3410f, -9.2483f, 15.9675f}),
            new P("wing_membrane_1_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{53.4000f, -7.5000f, 10.7500f}),
            new P("wing_membrane_2_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{47.8375f, -8.0000f, 15.7500f}),
            new P("wing_membrane_3_r", "wing_forearm_r", new float[]{-26.7100f, 20.2500f, 10.0000f}, new float[]{25.5875f, -5.5000f, 15.2500f}),
            new P("foreleg_upper_l", "torso", new float[]{14.4000f, 0.0000f, 17.0000f}, new float[]{-7.6975f, 11.5700f, -9.6150f}),
            new P("foreleg_lower_l", "foreleg_upper_l", new float[]{17.0000f, -8.7000f, 20.7000f}, new float[]{-9.7300f, 18.9100f, -14.2850f}),
            new P("foreleg_claw_l", "foreleg_lower_l", new float[]{18.2000f, -14.0000f, 24.6000f}, new float[]{-10.2000f, 22.7300f, -17.9425f}),
            new P("wing_arm_l", "torso", new float[]{14.7500f, 3.2000f, 13.1000f}, new float[]{-11.9260f, -0.7050f, -2.0000f}),
            new P("wing_forearm_l", "wing_arm_l", new float[]{25.8000f, 9.0000f, 7.0000f}, new float[]{-26.8377f, -10.1125f, -1.5250f}),
            new P("wing_finger_1_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-52.7355f, -7.5412f, 4.2175f}),
            new P("wing_finger_2_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-46.8615f, -8.1082f, 11.0175f}),
            new P("wing_finger_3_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-39.3410f, -9.2483f, 15.9675f}),
            new P("wing_membrane_1_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-53.4000f, -7.5000f, 10.7500f}),
            new P("wing_membrane_2_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-47.8375f, -8.0000f, 15.7500f}),
            new P("wing_membrane_3_l", "wing_forearm_l", new float[]{42.7100f, 20.2500f, 10.0000f}, new float[]{-25.5875f, -5.5000f, 15.2500f})
    );

    private IgnisParts() {
    }
}
