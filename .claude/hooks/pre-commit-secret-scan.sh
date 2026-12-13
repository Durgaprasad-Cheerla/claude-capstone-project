#!/usr/bin/env bash
# PreToolUse hook (Bash). Reads the tool-call JSON on stdin.
# Only scans when the command actually runs `git commit`; blocks it if the
# staged diff contains an obvious secret pattern. Exits non-zero to block.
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

# Only act on commands that actually invoke git commit.
if ! printf '%s' "$command_str" | grep -qE 'git[[:space:]]+commit'; then
  exit 0
fi

diff_output="$(git diff --cached 2>/dev/null || true)"
if [ -z "$diff_output" ]; then
  exit 0
fi

# Patterns that are secrets regardless of surrounding text.
hard_patterns=(
  'AKIA[0-9A-Z]{16}'
  'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY'
)

for pat in "${hard_patterns[@]}"; do
  if printf '%s' "$diff_output" | grep -qE "$pat"; then
    echo "BLOCKED (pre-commit secret scan): staged diff matches pattern '$pat'." >&2
    echo "Remove the secret from the staged changes before committing. See standards/AGENT_PROTOCOL.md: Zero Secrets." >&2
    exit 2
  fi
done

# Assignment-style secrets: a variable such as password, api key, secret, or
# token set to a real-looking value (8+ chars), excluding placeholder text.
assign_matches="$(printf '%s' "$diff_output" | grep -iEo '(password|passwd|pwd|secret|token|api[_-]?key|apikey)[[:space:]]*[:=][[:space:]]*["'"'"']?[A-Za-z0-9_/+.-]{8,}' || true)"

if [ -n "$assign_matches" ]; then
  non_placeholder="$(printf '%s\n' "$assign_matches" | grep -viE 'changeme|example|placeholder|xxxxxxxx|your[_-]?(key|token|secret)|dummy|fake|replace[_-]?me|<.*>|\$\{' || true)"
  if [ -n "$non_placeholder" ]; then
    echo "BLOCKED (pre-commit secret scan): staged diff contains a likely credential assignment:" >&2
    printf '%s\n' "$non_placeholder" >&2
    echo "Remove the secret from the staged changes before committing. See standards/AGENT_PROTOCOL.md: Zero Secrets." >&2
    exit 2
  fi
fi

exit 0
