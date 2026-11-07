# EV-08 — Dataset inventory and network boundary

**Supports:** `1 Inventory`, Network access row.

**Source:** `docs/artifacts/artifact2/dataset_inventory.md`

**Evidence:** El registro declara que el procesamiento es 100% on-device: sensores, eventos táctiles y patrones de uso no salen del dispositivo; entrenamiento e inferencia son locales.

**Scope assessed:** Mantener el núcleo de monitoreo sin permiso `INTERNET`.

**Limitation:** El proyecto aún no tiene `AndroidManifest.xml`; la ausencia real del permiso debe verificarse al crear la app.
