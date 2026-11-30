#!/usr/bin/env bash
# 校验手机侧 HTTP 推流（Range / 416 / HEAD / 断线 / DIDL 一致性）。
# 只用 JDK + 已编译的 Kotlin 类，不需要手机也不需要模拟器。
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(cd .. && pwd)"
CLASSES="$ROOT/app/build/tmp/kotlin-classes/release"
STDLIB=$(find "$HOME/.gradle/caches" -name 'kotlin-stdlib-2.2.20.jar' | head -1)
if [[ ! -d $CLASSES || -z $STDLIB ]]; then
  echo "先跑一次 ../gradlew assembleRelease（需要 kotlin-classes 与 kotlin-stdlib）" >&2
  exit 1
fi
OUT=$(mktemp -d)
javac -cp "$CLASSES:$STDLIB" -d "$OUT" CastStreamCheck.java
java -cp "$CLASSES:$STDLIB:$OUT" CastStreamCheck
rc=$?
rm -rf "$OUT"
exit $rc
