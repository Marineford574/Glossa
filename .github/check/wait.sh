#!/bin/sh
# The emulator is ready before the app is built: waits for the app of this run (the artifact "emulator") and unpacks it here (26 Dec 2026).
for i in $(seq 1 120); do
  if gh run download "$GITHUB_RUN_ID" -R "$GITHUB_REPOSITORY" -n emulator 2> /dev/null; then exit 0; fi
  end=$(gh api "repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs" -q '.jobs[] | select(.name == "build") | .conclusion // ""')
  case "$end" in failure|cancelled|skipped) echo "::error::The app was not built"; exit 1;; esac
  sleep 5
done
echo "::error::The app was not there after 10 minutes"
exit 1
