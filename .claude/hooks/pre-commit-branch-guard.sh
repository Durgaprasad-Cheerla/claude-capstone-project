#!/usr/bin/env bash
# PreToolUse hook (Bash). Reads the tool-call JSON on stdin.
# Blocks `git commit` on master/main while a pipeline run is in progress
# (pipeline-state.md "Story reference" is no longer "Not Found"). Pipeline work must happen on a
# feature branch so the Stage 8 PR can go feature-branch -> master.
# Framework maintenance (no active run) is not blocked.
set -u

input_json="$(cat)"

command_str="$(printf '%s' "$input_json" | python -c '
import json, sys
try:
    data = json.load(sys.stdin)
    print(data.get("tool_input", {}).get("command", ""))
except Exception:
    print("")
' 2>/dev/null)"

if ! printf '%s' "$command_str" | grep -qE 'git[[:space:]]+commit'; then
  exit 0
fi

repo_root="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
state="$repo_root/pipeline-state.md"
[ -f "$state" ] || exit 0

story_line="$(grep -m1 -E '^- \*\*Story reference:\*\*' "$state" || true)"
if printf '%s' "$story_line" | grep -qi 'Not Found'; then
  exit 0   # no active run
fi

branch="$(git branch --show-current 2>/dev/null || true)"
case "$branch" in
  master|main)
    echo "BLOCKED (branch guard): a pipeline run is active but you are on '$branch'." >&2
    echo "Create a feature branch first, e.g. 'git switch -c feature/<story-key>', then commit again." >&2
    echo "Uncommitted changes move with you; the Stage 8 PR will go feature-branch -> master." >&2
    exit 1
    ;;
esac
exit 0
