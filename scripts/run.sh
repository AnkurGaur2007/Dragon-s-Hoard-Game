#!/usr/bin/env bash
# Run the built jar. No arguments: build if missing, then serve. Else: scripts/run.sh solve --level c01
set -euo pipefail
cd "$(dirname "$0")/.."
JAR=target/dragons-hoard.jar
if [ "$#" -eq 0 ]; then
  if [ ! -f "$JAR" ]; then
    MVN="${MVN:-$(./scripts/mvn-path.sh 2>/dev/null || echo mvn)}"
    "$MVN" -q -B package
  fi
  set -- serve
fi
if [ ! -f "$JAR" ]; then
  echo "missing $JAR; run scripts/qa.sh first" >&2
  exit 1
fi
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
[ -x "$JAVA" ] || JAVA=java
exec "$JAVA" -jar "$JAR" "$@"
