#!/usr/bin/env bash
# WoodhavenCore 플러그인 빌드: 서버의 Paper 라이브러리와 EssentialsX를 classpath로 javac 컴파일 후 jar로 묶는다.
set -euo pipefail
cd "$(dirname "$0")"
SERVER=..
JDK="$USERPROFILE/curseforge/minecraft/Install/runtime/java-runtime-delta/windows-x64/java-runtime-delta/bin"
CP=$(find "$SERVER/libraries" -name '*.jar' | tr '\n' ';')"$SERVER/plugins/EssentialsX-2.22.0.jar"
rm -rf out && mkdir -p out
"$JDK/javac" -encoding UTF-8 --release 21 -nowarn -cp "$CP" -d out $(find src -name '*.java')
cp src/plugin.yml src/shops.yml src/config.yml out/
(cd out && "$JDK/jar" cf ../WoodhavenCore.jar .)
# 기본은 테스트 서버(C:/Users/junmi/WoodhavenTestServer)에 넣는다. 실제 서버에 넣으려면: bash build.sh live
if [ "${1:-}" = "live" ]; then
  cp WoodhavenCore.jar "$SERVER/plugins/WoodhavenCore.jar"
  echo "built -> LIVE server plugins/WoodhavenCore.jar"
else
  cp WoodhavenCore.jar "$SERVER/../WoodhavenTestServer/plugins/WoodhavenCore.jar"
  echo "built -> TEST server plugins/WoodhavenCore.jar"
fi
