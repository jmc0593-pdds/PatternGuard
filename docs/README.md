# Documentation

Project documentation for PatternGuard. Architecture documents describe the implemented Android research prototype and distinguish implemented behavior from deferred design proposals.

## Contents

| Path | Content |
| --- | --- |
| [`Project description.md`](<Project description.md>) | Original capstone project description (Spanish): problem, approach, and scope. |
| `Proyecto Capstone - 25009590.pdf` | Capstone project document. |
| [`architecture/android_app/`](architecture/android_app/README.md) | Android app architecture: components, enrollment, model lifecycle, permissions, configuration, project setup, and testing. |
| [`architecture/feature_extractor/`](architecture/feature_extractor/README.md) | Feature extractor contracts: pipeline, data model, and retention policy. |
| [`architecture/window_statistics/`](architecture/window_statistics/README.md) | Windowing rules and the 29-value feature schema (`feature_vector_spec.json`). |
| [`ui/`](ui/README.md) | UI design: `mockups.html`, light/dark PNG exports, information architecture, and design tokens. |
| [`feedback.md`](feedback.md), [`feedback_analysis.md`](feedback_analysis.md) | Instructor feedback on validation methodology (HMOG, EER/FAR/FRR) and its analysis (Spanish). |
| [`notes.md`](notes.md) | Personal study notes on Android services (Spanish). |
| `pattern_guard_diagram.png` | High-level architecture diagram. |

## Where to start

1. Root [`README.md`](../README.md) for the problem, approach, and build commands.
2. [`architecture/android_app/README.md`](architecture/android_app/README.md) for what is and is not implemented.
3. [`architecture/window_statistics/README.md`](architecture/window_statistics/README.md) for the numerical contracts shared by the Python prototype and the Kotlin modules.

## Removed content

Capstone artifacts, evaluation summaries, presentations, and experiment results previously under `docs/artifacts/`, `docs/evaluation/`, `docs/presentations/`, and `docs/results/` were removed in commits `bb97e81` and `4f6f7fa`. Recover them from git history if needed, for example:

```powershell
git show bb97e81^:docs/results/resource-measurements-2026-11-29.md
git ls-tree -r --name-only 4f6f7fa^ -- docs/artifacts
```

## Conventions

- Files and development artifacts are written in English; a few early documents (project description, feedback, notes) remain in Spanish.
- Numbers in UI mockups are illustrative.
- Neither the documents nor the tests establish identity or authentication claims; thresholds and schemas are candidates under evaluation.
