# EV-09 — Signal capture architecture review

**Supports:** `2 Threats`, STRIDE row `S — Spoofing`.

**Sources:** `docs/architecture/feature_extractor/pipeline.md`, `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** El pipeline consume eventos producidos durante el uso del dispositivo y los agrega por ventanas. El diseño no define una identidad autenticada por ventana; por tanto, un usuario secundario/intruso podría generar observaciones tratadas como baseline si ocurren durante enrollment o reentrenamiento.

**Limitation:** Revisión de diseño, no prueba empírica de suplantación.
