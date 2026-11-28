#!/usr/bin/env bash
set -euo pipefail

# Restore script for ac8227l_f3377cadd0388af (8227L_demo)
# Usage: ./restore.sh [adb_target]
TARGET="${1:-10.147.197.46:5555}"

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
