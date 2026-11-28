#!/usr/bin/env bash
set -euo pipefail

# Restore script for ceres_6860d587c74885f0 (K2401/K2401P/k2401M)
# Usage: ./restore.sh [adb_target]
TARGET="${1:-192.168.43.246:5555}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEBLOATED_FILE="$SCRIPT_DIR/debloated.txt"

if [[ ! -f "$DEBLOATED_FILE" ]]; then
  echo "Error: $DEBLOATED_FILE not found."
  exit 1
fi

while IFS= read -r pkg || [[ -n "$pkg" ]]; do
  [[ -z "$pkg" || "$pkg" == \#* ]] && continue
  echo "Enabling $pkg..."
  adb -s "$TARGET" shell pm enable "$pkg"
done < "$DEBLOATED_FILE"

echo "Restore complete for $TARGET."
