# EV-18 — Action inventory

**Supports:** `2 Threats`, STRIDE row `R — Repudiation`.

**Source:** `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** `ACT-03` registra `Log de eventos → Room DB` como acción de respuesta. Sin IDs, timestamps, score, política y ventana asociada, una acción no puede reconstruirse de forma auditable.

**Recommended control:** Log local mínimo, durable y con retención limitada; sin coordenadas crudas ni contenido sensible.

**Limitation:** El esquema concreto de auditoría aún no está definido.
