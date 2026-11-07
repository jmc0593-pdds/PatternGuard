# EV-31 — Data boundary review

**Supports:** `3 Injection & permissions`, Network access row.

**Source:** `docs/artifacts/artifact2/dataset_inventory.md`

**Evidence:** El registro de gobernanza declara entrenamiento e inferencia 100% on-device y ausencia de envío de datos de sensores/comportamiento a servidores.

**Control:** Mantener el núcleo sin `INTERNET`; cualquier exportación o sincronización futura requiere revisión de seguridad y consentimiento separados.

**Limitation:** La ausencia del permiso de red debe verificarse en el `AndroidManifest.xml` cuando exista.
