# EV-23 — Design simulation note

**Supports:** `3 Injection & permissions`, Result row.

**Finding:** Si el sistema no distingue quién generó una ventana, el modelo puede aprender de un intruso. Si el Reactor actúa sobre un solo score, entradas malformadas pueden producir falsas alertas o bloqueos.

**Status:** Resultado esperado por revisión de diseño, no resultado observado en runtime.

**Required verification:** Repetir cuando exista app con datos sintéticos, permisos reales y logs de Reactor.
