#!/usr/bin/env bash
# Bump the SDK version, commit, and tag it — one command.
#   ./release.sh 1.0.1
set -euo pipefail

if [ $# -ne 1 ]; then
  echo "usage: ./release.sh <version>   e.g. ./release.sh 1.0.1"
  exit 1
fi

NEW="$1"
if ! [[ "$NEW" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9.]+)?$ ]]; then
  echo "error: '$NEW' is not a valid semver (expected e.g. 1.0.1 or 1.1.0-beta1)"
  exit 1
fi

OLD=$(grep '^SDK_VERSION=' gradle.properties | cut -d= -f2)
echo "  $OLD  ->  $NEW"

if git rev-parse "v$NEW" >/dev/null 2>&1; then
  echo "error: tag v$NEW already exists. Versions are immutable — pick a new one."
  exit 1
fi

# Portable in-place sed (works on both GNU and BSD/macOS).
sed -i.bak "s/^SDK_VERSION=.*/SDK_VERSION=$NEW/" gradle.properties && rm -f gradle.properties.bak

git add gradle.properties
git commit -m "Release $NEW"
git tag -a "v$NEW" -m "Release $NEW"

echo
echo "Done locally. Push it to trigger publishing:"
echo "  git push && git push origin v$NEW"
