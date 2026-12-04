달빛 마녀 새 6스킬 + 충돌/잔류 이펙트

원본 한 파일의 그룹을 개별 모델로 분리해 배치하세요. 그룹은 편집상 같은 원점에 겹쳐 있습니다.
각 그룹 좌표는 바닥 중심 0,0,0이며 전방 +Z. 별/봉인석은 중심 높이를 조정하여 배치하세요.
직선 파츠는 원점부터 +Z로 24px, 꼬리는 -Z입니다. 별똥별 꼬리는 +Y입니다.
JSON은 X/Z에 +8 적용. 원본/JSON 모두 좌표 -16..32 및 그룹당 150큐브 이하 검사.
공유 텍스처: witch_fx_armor / witch_fx_glow, 각 128×128. UV 변환 시 /8.
JSON 텍스처 경로 woodhaven:item/witch_fx_armor, woodhaven:item/witch_fx_glow.

예고 → 공격 → 충돌 → 잔류 파츠는 서버에서 단계별로 나타내고 제거해야 합니다.
모든 파츠를 한꺼번에 표시하지 마세요. 각 파츠는 정적 모델이며 애니메이션/판정은 포함하지 않습니다.
독: 병 → splash + bottle_shards → residue + cloud a/b/c. 잔류 4초.
초승달: warning 2초 → blade + trail → hit → dissolve. 이동거리 22칸.
달빛: mark 1.5초 → column → impact + debris → afterglow.
사슬: warning 1초 → segment 반복배치 6줄/1.5초 간격 → hit 또는 break.
별: mark 순차 표시 → falling_star + tail → impact + fragments → crater. 실제 9개.
결계: grid_segment 반복 격자 + safe_circle + seal_stone 3개.
봉인석 피격 hit / 파괴 broken, 세 개 파괴 후 collapse + vulnerability_aura 8초.
격자 크기·간격·사슬 이동속도·별 낙하 간격·피해 수치 등 미지정 값은 구현자가 설정하세요.

안전 원 내부는 채우지 않아 플레이어와 바닥 판독을 방해하지 않습니다. 안전 판정은 서버에서 계산합니다.
구름은 불투명 블록 조각입니다. 연기와 잔광은 파티클을 함께 사용하고 점차 축소/제거하세요.
PNG 이름만으로 발광하지 않으며 서버 brightness/발광팩 설정이 필요합니다.
integration.json의 게임 크기는 초승달 선 길이를 제외하면 이전 컨셉 기반 제안값입니다.
reference_design_px와 reference_game_blocks는 모델별 반경/길이/높이 기준값입니다.
column은 높이, 원형 바닥 이펙트는 반경, 직선/꼬리는 길이, 기타는 폭 기준입니다.
item_display_scale은 최종 절대 배율(16px=1블록)이며 필요 시 서버 크기에 맞춰 조정하세요.
모델 크기와 공격 판정 크기를 혼동하지 마세요. 실게임 및 Blockbench 실기동 테스트 미실행.
preview.png는 정적 형상 확인용 자체 렌더이며 실제 발광/애니메이션 화면이 아닙니다.
