# PatternGuard — AI Asset Inventory

> Registro central de todos los activos del sistema. Un activo no es solo el
> sistema completo: también son sus partes (componentes, fuentes de señal,
> datasets, artefactos de modelo, dependencias externas y acciones).

## Sistema

| ID      | Asset                                                        | Type             | Owner  | Risk | Status |
|---------|--------------------------------------------------------------|------------------|--------|------|--------|
| SYS-001 | PatternGuard — autenticación continua del owner en Android   | System           | J. Cardona | High | Design |

## Modelo de ML

| ID      | Asset                                                          | Type                     | Owner  | Risk | Status |
|---------|----------------------------------------------------------------|--------------------------|--------|------|--------|
| MOD-01  | Isolation Forest (implementación propia en Kotlin, one-class)  | Anomaly detection model  | J. Cardona | High | Design |

## Datos y datasets

| ID      | Asset                                                              | Type                        | Owner  | Risk    | Status  |
|---------|-------------------------------------------------------------------|-----------------------------|--------|---------|---------|
| DAT-01  | Feature vectors de comportamiento del owner (Room DB, on-device)  | Dataset (generado local)    | J. Cardona | High    | Planned |
| DAT-02  | Configuración: umbral de anomalía + estado de enrollment          | Config store (SharedPrefs)  | J. Cardona | Limited | Planned |
| DAT-03  | Modelo serializado: árboles de aislamiento + baseline del owner   | Model artifact              | J. Cardona | High    | Planned |
| DAT-04  | Dataset público HMOG / UCI HAR (prototipado en Python, solo dev)  | Dataset · 3rd party         | J. Cardona | Limited | Planned |

## Componentes de software

| ID      | Asset                                                              | Type                  | Risk    | Status  |
|---------|-------------------------------------------------------------------|-----------------------|---------|---------|
| CMP-01  | ForegroundService (captura continua de sensores)                   | Android service       | High    | Planned |
| CMP-02  | AccessibilityService (touch/scroll system-wide)                    | Android service       | High    | Planned |
| CMP-03  | IME personalizado (typing dynamics)                                | Android IME           | High    | Future  |
| CMP-04  | UsageStatsCollector (sesiones y apps usadas)                       | Software component    | Limited | Planned |
| CMP-05  | FeatureExtractor (ventanas de N seg → vector de features)          | Software component    | High    | Planned |
| CMP-06  | EnrollmentManager (calibración del baseline)                       | Software component    | High    | Planned |
| CMP-07  | WorkManager job (reentrenamiento periódico, ventana deslizante)    | Software component    | Limited | Planned |
| CMP-08  | Reactor (evalúa anomaly score vs umbral y dispara acciones)        | Software component    | High    | Planned |
| CMP-09  | Activity de enrollment/calibración                                 | UI component          | Limited | Planned |
| CMP-10  | Activity principal (estado, score actual, configuración)           | UI component          | Limited | Planned |

## Fuentes de señal (inputs del modelo)

| ID      | Asset                                                        | Type            | Risk    | Status  |
|---------|--------------------------------------------------------------|-----------------|---------|---------|
| SRC-01  | SensorManager: acelerómetro + giroscopio                     | Sensor feed     | Limited | Planned |
| SRC-02  | AccessibilityEvents: touch, scroll, swipe, app activa        | Event feed      | High    | Planned |
| SRC-03  | KeyEvent timestamps: dwell time / flight time                | Event feed      | High    | Future  |
| SRC-04  | UsageStatsManager: UsageStats / UsageEvents                  | Platform API feed | Limited | Planned |

## Acciones de respuesta

| ID      | Asset                                        | Type     | Risk    | Status  |
|---------|----------------------------------------------|----------|---------|---------|
| ACT-01  | Notificación al usuario                      | Response | Limited | Planned |
| ACT-02  | Bloqueo del dispositivo (Keyguard/DeviceAdmin)| Response | High    | Planned |
| ACT-03  | Log de eventos → Room DB                     | Response | Limited | Planned |

## Actores y dependencias externas

| ID      | Asset                                                                | Type                      | Risk | Status |
|---------|----------------------------------------------------------------------|---------------------------|------|--------|
| ACT-00  | Usuario principal (owner) / intruso potencial                        | Human actor               | High | N/A    |
| EXT-01  | Android OS: permisos Accessibility, PACKAGE_USAGE_STATS, FOREGROUND_SERVICE | Platform dependency · 3rd party | High | N/A    |

## Notas de riesgo

- **High**: componentes que procesan datos conductuales sensibles (biometría
  conductual implícita), el modelo que decide bloqueos, y AccessibilityService
  por la política estricta de Google Play ("Accessibility API — Permitted Use").
- **Limited**: componentes auxiliares, configuración local y acciones sin
  impacto destructivo.
- DAT-04 solo se usa en desarrollo para validar el algoritmo en Python; no forma
  parte del producto desplegado pero debe registrarse por gobernanza.
