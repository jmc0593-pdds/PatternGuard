# EV-16 — Model design review

**Supports:** `2 Threats`, STRIDE row `S — Spoofing / evasion`.

**Sources:** `kotlinAlgorithm/lib/src/main/kotlin/com/patternguard/isolationforest/IsolationForest.kt`, `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** El Isolation Forest produce un score de anomalía probabilístico, no una identidad criptográfica del usuario. Un intruso con comportamiento suficientemente parecido puede permanecer dentro del rango normal.

**Limitation:** La evasión real contra usuarios no fue medida; la evaluación HMOG queda pendiente.
