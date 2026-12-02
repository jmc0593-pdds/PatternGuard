# Final presentation — PatternGuard

Final capstone presentation in [Marp](https://marp.app/) format (Markdown → slides).
Unlike `presentation1` (project pitch), this deck reports the measured results from
`docs/results/` honestly, including missed participant windows and the possible
owner-motion false positive.

## Files

- `slides.md` — the presentation (Marp source)
- `slides_vivid.html` — hand-styled HTML deck (dark theme, animations, diagram lightbox);
  open directly in a browser, arrow keys / on-screen buttons to navigate
- `pattern_guard_diagram.png` — architecture diagram referenced in the deck
- `screenshots/` — real app captures taken from the `PatternGuard` AVD
  (`adb exec-out screencap`, 2026-12-01): status with capture running,
  review queue, settings, and diagnostics
- `slides.html` — exported Marp HTML (if generated)

## How to view it

### Option 1: VS Code (recommended)

1. Install the **Marp for VS Code** extension (`marp-team.marp-vscode`).
2. Open `slides.md` and use the preview button (or `Ctrl+Shift+V`).
3. Export to PDF, PPTX or HTML via `Marp: Export slide deck...`.

### Option 2: marp-cli

```bash
# HTML
npx @marp-team/marp-cli slides.md -o slides.html

# PDF
npx @marp-team/marp-cli slides.md -o slides.pdf

# PowerPoint
npx @marp-team/marp-cli slides.md -o slides.pptx
```

> Note: PDF/PPTX export requires Chrome/Chromium installed (marp-cli uses it to render).
