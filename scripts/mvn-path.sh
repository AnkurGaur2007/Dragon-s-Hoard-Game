#!/usr/bin/env bash
# Prints the Maven binary this checkout uses: $MVN, or a local Maven in /tmp, or mvn on PATH.
if [ -n "${MVN:-}" ] && command -v "$MVN" >/dev/null 2>&1; then
  command -v "$MVN"
  exit 0
fi
for candidate in /tmp/apache-maven-*/bin/mvn; do
  if [ -x "$candidate" ]; then
    echo "$candidate"
    exit 0
  fi
done
if command -v mvn >/dev/null 2>&1; then
  command -v mvn
  exit 0
fi
echo "mvn" >&2
exit 1
