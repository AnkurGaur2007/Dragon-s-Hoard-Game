#!/usr/bin/env bash
# Build, run selfcheck --http, then the optional browser QA (skip it with --no-browser).
set -uo pipefail
cd "$(dirname "$0")/.."
MVN="${MVN:-$(./scripts/mvn-path.sh 2>/dev/null || echo mvn)}"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
[ -x "$JAVA" ] || JAVA=java

BROWSER=1
SELF_ARGS=(--http)
for arg in "$@"; do
  case "$arg" in
    --no-browser) BROWSER=0 ;;
    --http) ;;
    *) SELF_ARGS+=("$arg") ;;
  esac
done

"$MVN" -q -B package || exit 1
"$JAVA" -jar target/dragons-hoard.jar selfcheck "${SELF_ARGS[@]}"
SELF=$?
if [ "$SELF" -ne 0 ]; then
  exit "$SELF"
fi
if [ "$BROWSER" -eq 1 ]; then
  bash scripts/browser-qa.sh
  exit $?
fi
echo "browser qa: skipped (--no-browser)"
exit 0
