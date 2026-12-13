#!/usr/bin/env bash
# Optional browser QA module (Playwright). Builds qa/ against the installed main artifact.
set -uo pipefail
cd "$(dirname "$0")/.."
MVN="${MVN:-$(./scripts/mvn-path.sh 2>/dev/null || echo mvn)}"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
[ -x "$JAVA" ] || JAVA=java

"$MVN" -q -B install -DskipTests || exit 1
"$MVN" -q -B -f qa/pom.xml compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt || exit 1
CP="qa/target/classes;$(cat qa/target/cp.txt)"

if [ ! -d "$HOME/AppData/Local/ms-playwright" ] && [ ! -d "$HOME/.cache/ms-playwright" ]; then
  echo "browser-qa: installing Chromium for Playwright"
  "$JAVA" -cp "$(cat qa/target/cp.txt)" com.microsoft.playwright.CLI install chromium >/dev/null 2>&1 \
    || echo "browser-qa: Chromium install failed, will try the Microsoft Edge channel"
fi

"$JAVA" -cp "$CP" com.dragonshoard.qa.BrowserQa
