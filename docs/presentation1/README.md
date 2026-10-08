# Presentación — patternGuard

Presentación en formato [Marp](https://marp.app/) (Markdown → slides).

## Archivos

- `slides.md` — la presentación
- `pattern_guard_diagram.png` — diagrama de arquitectura referenciado en la presentación

## Cómo verla

### Opción 1: VS Code (recomendada)

1. Instala la extensión **Marp for VS Code** (`marp-team.marp-vscode`).
2. Abre `slides.md` y usa el botón de preview (o `Ctrl+Shift+V`).
3. Desde la extensión puedes exportar a PDF, PPTX o HTML (`Marp: Export slide deck...`).

### Opción 2: marp-cli

```bash
# HTML
npx @marp-team/marp-cli slides.md -o slides.html

# PDF
npx @marp-team/marp-cli slides.md -o slides.pdf

# PowerPoint
npx @marp-team/marp-cli slides.md -o slides.pptx
```

> Nota: exportar a PDF/PPTX requiere Chrome/Chromium instalado (marp-cli lo usa para renderizar).
