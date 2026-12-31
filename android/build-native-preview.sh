#!/usr/bin/env bash
# Legacy native-only entrypoint was superseded in this hybrid branch.
set -euo pipefail
printf "%s\n" "Use android/build-hybrid-release.sh for the reviewed hybrid UI and configured Firebase release variant." >&2
exit 2
