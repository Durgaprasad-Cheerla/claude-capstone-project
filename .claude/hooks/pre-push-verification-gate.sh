#!/usr/bin/env bash
# PreToolUse hook (Bash). Reads the tool-call JSON on stdin.
# Only acts when the command runs `git push` or `gh pr create`; blocks it
# unless verification-report.md exists and shows a passing verdict.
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

if ! printf '%s' "$command_str" | grep -qE 'git[[:space:]]+push|gh[[:space:]]+pr[[:space:]]+create'; then
  exit 0
fi

repo_root="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
report="$repo_root/verification-report.md"

if [ ! -f "$report" ]; then
  echo "BLOCKED (verification gate): verification-report.md not found at repo root." >&2
  echo "Run the /verify pipeline stage first and get an approved verification report before pushing or opening a PR." >&2
  exit 2
fi

if ! grep -qF 'Verdict: Passed' "$report"; then
  echo "BLOCKED (verification gate): verification-report.md does not record 'Verdict: Passed'." >&2
  echo "Run the /verify pipeline stage first and get an approved verification report before pushing or opening a PR." >&2
  exit 2
fi

exit 0
