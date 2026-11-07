# EV-14 — Window statistics contract

**Supports:** `2 Threats`, STRIDE row `T — Tampering` para FeatureExtractor.

**Source:** `docs/architecture/window_statistics/README.md`

**Evidence:** El contrato exige rechazar muestras no finitas, gestos inválidos, duraciones no positivas y mezclas entre sesiones. También exige metadatos de disponibilidad y rechazo.

**Limitation:** El contrato no está implementado en Android; la validación real aún debe probarse en el extractor.
