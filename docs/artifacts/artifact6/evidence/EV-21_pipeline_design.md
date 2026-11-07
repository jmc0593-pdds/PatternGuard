# EV-21 — Pipeline trigger design

**Supports:** `3 Injection & permissions`, Trigger row.

**Source:** `docs/architecture/feature_extractor/pipeline.md`

**Evidence:** Durante enrollment se conservan eventos y vectores para el baseline; después, `WorkManager` consulta vectores de la ventana deslizante para reentrenamiento.

**Limitation:** El diseño no especifica cómo excluir ventanas generadas por usuarios secundarios durante esas fases.
