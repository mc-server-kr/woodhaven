# Woodhaven

숲과 강 사이 목재 마을을 배경으로 한 마인크래프트 RPG 서버예요. Paper 1.21.10 위에서 자체 플러그인 **WoodhavenCore**로 돌아가요.

## 들어 있는 것

| 폴더 / 파일 | 내용 |
|---|---|
| `plugin-src/src/` | WoodhavenCore 플러그인 Java 소스 (보스, 강화, 수렵 섬, 광산, 상점, 농사, 요리, 도감 등) |
| `plugin-src/*.py` | 리소스팩·모델·UI 그림 생성 스크립트 |
| `plugin-src/models/` | Blockbench 모델 원본 (보스, 이펙트, 아이템) |
| `plugins/WoodhavenCore/` | 서버에서 쓰는 설정(`config.yml`, `shops.yml`), 리소스팩(`pack.zip`), 보스 경기장 구조물(`structures/`), 수렵 섬 데이터 |
| `woodhaven-schematics/` | 마을·광장·보스 경기장 구조물 생성 스크립트 |
| `hunt_reborn/` | 수렵 섬 월드 (새 맵) |
| `*.md` | 기획 문서, 공지, 인수인계 문서 |
| `server.properties.example` | 서버 설정 예시 (비밀값은 비워 둠) |

## 빠져 있는 것 (`.gitignore`)

- **Paper 서버 jar, `libraries/`, `versions/`, `cache/`**: Mojang 코드가 들어 있어 재배포하지 않아요. [papermc.io](https://papermc.io)에서 1.21.10 빌드 130을 받으면 돼요.
- **본 월드 `woodhaven`, 네더, 엔드, 예전 수렵 월드 `hunt`**: 1.5GB가 넘어서 따로 압축해 공유해요.
- **`server.properties`, 로그, 플레이어 접속 기록(IP 포함), Essentials 유저 데이터**: 비밀값과 개인정보라서 빼요.
- **빌드된 jar, 백업, 미리보기 임시 파일**

## 빌드와 실행

```bash
bash plugin-src/build.sh        # 테스트 서버로 빌드
bash plugin-src/build.sh live   # 본섭으로 빌드
```

- 자바는 Java 21이 필요해요. `start.bat`은 CurseForge에 들어 있는 Java 21을 써요.
- `start.bat`으로 켜고, 콘솔에 `stop`을 입력해서 꺼요.
- 테스트 서버(포트 25567)에서 먼저 확인하고, 본섭(포트 25565)에는 확인된 것만 넣어요.
