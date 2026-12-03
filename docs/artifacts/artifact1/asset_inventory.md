# PatternGuard — Inventario de activos de IA

> Registro central de todos los activos del sistema. Un activo no es solo el
> sistema completo: también son sus partes (componentes, fuentes de señal,
> datasets, artefactos de modelo, dependencias externas y acciones).
>
> Estados usados: **Implemented** (existe en la app actual), **Descoped**
> (decisión registrada en `capstone-scope.md`: fuente system-wide fuera del
> alcance, captura `MOTION_ONLY`), **Future** (trabajo futuro declarado),
> **In use (dev only)** (solo desarrollo/validación, no se despliega).

## Sistema

| ID      | Asset                                                        | Type   | Owner      | Risk | Status                 |
|---------|--------------------------------------------------------------|--------|------------|------|------------------------|
| SYS-001 | PatternGuard — autenticación continua del owner en Android   | System | J. Cardona | High | Implemented (pilot)    |

## Modelo de ML

| ID      | Asset                                                          | Type                     | Owner      | Risk | Status      |
|---------|----------------------------------------------------------------|--------------------------|------------|------|-------------|
| MOD-01  | Isolation Forest (implementación propia en Kotlin, one-class)  | Anomaly detection model  | J. Cardona | High | Implemented |

## Datos y datasets

| ID      | Asset                                                              | Type                        | Owner      | Risk    | Status            |
|---------|-------------------------------------------------------------------|-----------------------------|------------|---------|-------------------|
| DAT-01  | Feature vectors de comportamiento del owner (Room DB, on-device)  | Dataset (generado local)    | J. Cardona | High    | Implemented       |
| DAT-02  | Configuración: umbral de anomalía + estado de enrollment          | Config store (SharedPrefs)  | J. Cardona | Limited | Implemented       |
| DAT-03  | Modelo serializado: árboles de aislamiento + baseline del owner   | Model artifact              | J. Cardona | High    | Implemented       |
| DAT-04  | Dataset público HMOG (prototipado en Python, solo dev)            | Dataset · 3rd party         | J. Cardona | Limited | In use (dev only) |

## Componentes de software

| ID      | Asset                                                              | Type                  | Risk    | Status                |
|---------|-------------------------------------------------------------------|-----------------------|---------|-----------------------|
| CMP-01  | MonitoringForegroundService (captura continua de sensores)         | Android service       | High    | Implemented           |
| CMP-02  | AccessibilityService (touch/scroll system-wide)                    | Android service       | High    | Descoped              |
| CMP-03  | IME personalizado (typing dynamics)                                | Android IME           | High    | Future                |
| CMP-04  | UsageStatsCollector (sesiones y apps usadas)                       | Software component    | Limited | Descoped              |
| CMP-05  | CaptureEngine + CaptureRepository + WindowFeatureExtractor         | Software component    | High    | Implemented           |
|         | (ventanas de 30 s → vector canónico de 29 valores)                 |                       |         |                       |
| CMP-06  | EnrollmentManager (calibración del baseline)                       | Software component    | High    | Implemented           |
| CMP-07  | RetrainWorker / WorkManager (reentrenamiento periódico)            | Software component    | Limited | Descoped              |
| CMP-08  | Reactor (evalúa anomaly score vs umbral y dispara acciones)        | Software component    | High    | Descoped              |
| CMP-09  | Pantallas de enrollment/calibración                                | UI component          | Limited | Implemented           |
| CMP-10  | Pantalla principal + settings + diagnóstico (StatusViewModel)      | UI component          | Limited | Implemented           |
| CMP-11  | ModelStore + AtomicFile (persistencia atómica del modelo)          | Software component    | High    | Implemented           |

## Fuentes de señal (inputs del modelo)

| ID      | Asset                                                        | Type              | Risk    | Status      |
|---------|--------------------------------------------------------------|-------------------|---------|-------------|
| SRC-01  | SensorManager: aceleración lineal + giroscopio               | Sensor feed       | Limited | Implemented |
| SRC-02  | AccessibilityEvents: touch, scroll, swipe, app activa        | Event feed        | High    | Descoped    |
| SRC-03  | KeyEvent timestamps: dwell time / flight time                | Event feed        | High    | Future      |
| SRC-04  | UsageStatsManager: UsageStats / UsageEvents                  | Platform API feed | Limited | Descoped    |

## Acciones de respuesta

| ID      | Asset                                        | Type     | Risk    | Status                |
|---------|----------------------------------------------|----------|---------|-----------------------|
| ACT-01  | Notificación al usuario                      | Response | Limited | Descoped              |
| ACT-02  | Bloqueo del dispositivo (Keyguard/DeviceAdmin)| Response | High    | Descoped              |
| ACT-03  | Log de eventos → Room DB (score_logs)        | Response | Limited | Implemented (parcial) |

## Actores y dependencias externas

| ID      | Asset                                                                | Type                      | Risk | Status |
|---------|----------------------------------------------------------------------|---------------------------|------|--------|
| ACT-00  | Usuario principal (owner) / intruso potencial                        | Human actor               | High | N/A    |
| EXT-01  | Android OS: sensores, sandbox, FOREGROUND_SERVICE specialUse         | Platform dependency · 3rd party | High | N/A    |

## Evaluación detallada por activo

Cada activo se evalúa en tres dimensiones de impacto (C = confidencialidad,
I = integridad, A = disponibilidad, escala Alto/Medio/Bajo), su amenaza
principal, los controles existentes y el riesgo residual asumido.

### Sistema y modelo

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| SYS-001 | Alto | Alto | Medio | Un intruso usa el dispositivo desbloqueado sin ser detectado (falso negativo sostenido) | Pipeline 100% on-device; enrollment obligatorio antes de scoring; sin permiso de red | Alto — sin Reactor implementado, el sistema solo observa y registra; no responde todavía |
| MOD-01  | Medio | Alto | Medio | Baseline entrenado con datos contaminados (uso por terceros durante enrollment) degrada la detección | Enrollment manual iniciado por el owner; split 80/20 train/calibración; reemplazo atómico del modelo solo si el entrenamiento completa | Medio — no hay verificación de calidad del enrollment más allá del conteo de vectores |

### Datos y datasets

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| DAT-01  | Alto | Alto | Medio | Lectura de vectores conductuales (biometría implícita) por otra app o backup | Sin permiso de red; DB excluida de backup/transfer; retención 30 días; sandbox de app | Medio — un dispositivo con root queda fuera del modelo de amenaza (declarado) |
| DAT-02  | Bajo | Medio | Medio | Corrupción del estado de enrollment deja scoring en estado inconsistente | Máquina de estados IDLE→ENROLLING→CALIBRATING→ACTIVE; recuperación de CALIBRATING persistido | Bajo |
| DAT-03  | Medio | Alto | Medio | Sustitución o corrupción del baseline serializado altera o desactiva la detección | AtomicFile con fsync y recuperación; validación de artefacto al cargar; baseline corrupto se reporta, no se borra silenciosamente | Medio — sin integridad criptográfica (HMAC); escritura maliciosa con root no detectable |
| DAT-04  | Medio | Medio | Bajo | Uso del dataset HMOG fuera de su licencia research-only, o fuga hacia el producto | Git-ignored, nunca commiteado, borrado tras validación; no forma parte del artefacto desplegado | Bajo |

### Componentes de software

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| CMP-01  | Medio | Medio | Alto | Android mata el servicio (Doze, force-stop, reboot) y la captura se detiene en silencio | specialUse foreground service con notificación; START_STICKY con nueva sesión tras recovery | Medio — no hay BootReceiver ni restart tras force-stop; declarado en docs |
| CMP-02  | Alto | Alto | Bajo | Lectura de UI de otras apps = superficie de privacidad enorme; violación de política de Google Play | **Descoped**: no implementado; decisión documentada en `capstone-scope.md` | Bajo (eliminado del alcance) |
| CMP-03  | Alto | Alto | Bajo | Captura de keystrokes = patrón keylogger | **Future**: no implementado; requeriría evaluación de política antes de cualquier diseño | Bajo (eliminado del alcance) |
| CMP-04  | Medio | Medio | Bajo | Estadísticas de uso de apps revelan hábitos sensibles | **Descoped** con CMP-02 | Bajo |
| CMP-05  | Medio | Alto | Medio | Ventanas mal segmentadas o vectores corruptos degradan silenciosamente el scoring | Ventanas de 30 s con gracia de 2 s; extractor stateless por ventana; checkpoint transaccional; exclusión de ventanas parciales iniciales; contadores de descarte | Bajo-Medio — sin monitoreo de deriva de calidad de features |
| CMP-06  | Medio | Alto | Medio | Enrollment incompleto o reset parcial deja el sistema en estado ambiguo | Transiciones de estado persistidas; reset con confirmación UI; purga de vectores/raw/score history; fallos parciales reportados para reintento | Medio — file + Room no son una transacción única (declarado) |
| CMP-07  | Bajo | Medio | Bajo | Reentrenamiento automático sobre ventana deslizante amplifica baseline contaminado | **Descoped**: no implementado; cualquier reentrenamiento futuro requiere evaluación previa | Bajo (eliminado del alcance) |
| CMP-08  | Medio | Alto | Alto | Acción autónoma (bloqueo) por falso positivo = denegación de servicio al owner legítimo | **Descoped**: no implementado; el score solo se registra, nunca actúa | Bajo (eliminado del alcance) |
| CMP-09  | Bajo | Medio | Medio | Owner inicia/cancela enrollment sin entender el impacto | Confirmaciones explícitas; errores recuperables visibles; finish deshabilitado sin vectores | Bajo |
| CMP-10  | Bajo | Bajo | Medio | Errores de scoring/captura confundidos entre sí | Superficies de error separadas en Compose (enrollment/scoring vs captura) | Bajo |
| CMP-11  | Medio | Alto | Medio | Escritura interrumpida deja un baseline corrupto | AtomicFile: serialize → flush → fsync → finish; `failWrite` en error; cargas/escrituras sincronizadas | Bajo |

### Fuentes de señal

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| SRC-01  | Bajo | Medio | Alto | Entrega irregular de sensores (screen-off, batching device-specific) hace features no comparables | Timestamps de `SensorEvent` preservados; nominal sampling no declarado como garantía; validado en Pixel 8 y AVD | Medio — variabilidad entre dispositivos no medida exhaustivamente |
| SRC-02  | Alto | Medio | Bajo | Lectura de texto/jerarquía de UI de todas las apps | **Descoped** (ver CMP-02) | Bajo |
| SRC-03  | Alto | Medio | Bajo | Dwell/flight time = biometría de tecleo altamente identificable | **Future** (ver CMP-03) | Bajo |
| SRC-04  | Medio | Bajo | Bajo | Historial de uso de apps = metadato sensible | **Descoped** (ver CMP-04) | Bajo |

### Acciones de respuesta

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| ACT-01  | Bajo | Bajo | Medio | Notificación revela al intruso que fue detectado | **Descoped**: no implementado | Bajo |
| ACT-02  | Bajo | Alto | Alto | Bloqueo erróneo del owner = peor caso de falso positivo | **Descoped**: requiere política de histéresis/cooldown evaluada antes de implementarse | Bajo (eliminado del alcance) |
| ACT-03  | Medio | Medio | Bajo | Score logs acumulados forman un historial conductual consultable | Retención acotada vía purga de vectores/sesiones; log no es exactly-once (declarado) | Bajo-Medio |

### Actores y dependencias externas

| ID      | C | I | A | Amenaza principal | Controles existentes | Riesgo residual |
|---------|---|---|---|-------------------|----------------------|-----------------|
| ACT-00  | — | — | — | El intruso potencial es el adversario del sistema; el owner legítimo puede degradar su propio baseline con uso atípico | Enrollment manual; scores registrados para revisión | Medio — uso atípico prolongado del owner es una limitación declarada del enfoque one-class |
| EXT-01  | Bajo | Alto | Alto | Cambios de comportamiento del OS (Doze, restricciones de sensores, políticas Play) rompen supuestos del sistema | Menor superficie de permisos tras MOTION_ONLY (sin Accessibility ni Usage Stats) | Medio — dependencia inherente de la plataforma; se declara en límites del sistema |

## Resumen de la evaluación

- **Concentración del riesgo**: los activos High implementados son MOD-01,
  DAT-01, DAT-03, CMP-01, CMP-05, CMP-06 y CMP-11 — todos dentro del proceso
  de la app. Los activos High más peligrosos para privacidad (SRC-02, SRC-03,
  CMP-02, CMP-03, ACT-02) están **Descoped** o **Future**, es decir, el mayor
  riesgo residual fue eliminado por decisión de alcance, no por controles.
- **Debilidad estructural principal**: el sistema observa y registra pero no
  responde (CMP-08/ACT-01/ACT-02 descoped). Es una limitación honesta y
  declarada, no un defecto accidental.
- **Huecos declarados**: sin integridad criptográfica del baseline (DAT-03),
  sin BootReceiver (CMP-01), sin verificación de calidad del enrollment
  (MOD-01), root/jailbreak fuera del modelo de amenaza.

## Notas de riesgo

- **High**: componentes que procesan datos conductuales sensibles (biometría
  conductual implícita), el modelo que decide bloqueos, y AccessibilityService
  por la política estricta de Google Play ("Accessibility API — Permitted Use").
- **Limited**: componentes auxiliares, configuración local y acciones sin
  impacto destructivo.
- DAT-04 solo se usa en desarrollo para validar el algoritmo en Python; no forma
  parte del producto desplegado pero debe registrarse por gobernanza.
