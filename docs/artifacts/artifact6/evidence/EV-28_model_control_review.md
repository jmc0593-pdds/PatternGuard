# EV-28 — Model control review

**Supports:** `3 Injection & permissions`, Isolation Forest model + config row.

**Sources:** `docs/artifacts/artifact1/asset_inventory.md`, `kotlinAlgorithm/lib/src/main/kotlin/com/patternguard/isolationforest/IsolationForest.kt`

**Evidence:** El baseline y umbral controlan la decisión del sistema. El diseño resultante exige versionado, integridad, enrollment/reset autenticado por el propietario y procedencia de entradas de reentrenamiento.

**Limitation:** El código Kotlin implementa scoring, pero no persistencia/versionado/integridad del modelo.
