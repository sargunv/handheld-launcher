#!/usr/bin/env bash
# Fails when code in ui outside the design system draws for itself: raw text,
# colors, font sizes, backgrounds, shapes, size literals, or the old Palette.
# Screens compose the design's components instead, so the app has one look.
set -euo pipefail

cd "$(dirname "$0")/../.."

# Each rule: a regex for grep -E, and why it's not allowed.
rules=(
  'import com\.composeunstyled\.Text$|import androidx\.compose\.foundation\.text\.BasicText$|raw text: use the design'"'"'s Text with a role'
  '(^|[^A-Za-z0-9_.])Color(\(|\.[A-Z])|a color: use Design.colors'
  '[0-9]\.sp\b|a font size: use a TextRole'
  '\.background\(|a background: use a component'
  'RoundedCornerShape|a shape: use Design.shapes or a component'
  '(^|[^0-9.])([1-9][0-9]*(\.[0-9]+)?|0\.[0-9]*[1-9][0-9]*)\.dp\b|a size: use Design.space, Design.metrics or a component'
  '(^|[^A-Za-z0-9_])Palette\.|the old Palette: use Design.colors or a component'
)

files=()
while IFS= read -r file; do files+=("$file"); done < <(
  find ui/src -path '*Main/kotlin/*' -name '*.kt' -not -path '*/dev/sargunv/handheld/ui/design/*' | sort
)

# Prints each line of $1 that breaks a rule.
violations() {
  for rule in "${rules[@]}"; do
    grep -nE -- "${rule%|*}" "$1" | sed "s|^|$1:|; s|\$|  <- ${rule##*|}|" || true
  done
}

status=0
for file in "${files[@]}"; do
  found="$(violations "$file")"
  if [[ -n "$found" ]]; then
    echo "$found"
    status=1
  fi
done
exit "$status"
