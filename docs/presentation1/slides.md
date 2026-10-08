---
marp: true
theme: default
paginate: true
backgroundColor: #fff
style: |
  section {
    font-family: 'Segoe UI', Arial, sans-serif;
  }
  h1 {
    color: #1a5276;
  }
  img.diagram {
    max-height: 520px;
    display: block;
    margin: 0 auto;
  }
---

# Reconocimiento Continuo del Usuario Principal en Android

## mediante Sensores y Machine Learning

Jorge Mario Cardona Oliva — 25009590
Proyecto Capstone

---

## El problema

Los smartphones protegen el **acceso inicial** (PIN, huella, rostro), pero una vez desbloqueados...

- Cualquier persona puede usar el dispositivo libremente
- Si se presta el teléfono (hijo, hermano) o se pierde/roba desbloqueado, **no hay mecanismo** que detecte que el usuario actual no es el dueño

**Ventana de exposición real sin cobertura de seguridad**

---

## La solución

**Autenticación continua e implícita**

Un sistema en segundo plano que analiza patrones de comportamiento:

- Cómo toca la pantalla
- Cómo sostiene y mueve el teléfono
- Cómo escribe
- Cuánto tiempo usa cada app

→ Estima la **probabilidad** de que el usuario actual sea el propietario, **sin fricción** para el usuario legítimo.

---

## Señales capturadas

| Fuente | Señal |
|---|---|
| ForegroundService (SensorManager) | Acelerómetro y giroscopio en continuo |
| AccessibilityService | Touch / scroll en todo el sistema |
| IME personalizado (futuro) | Typing dynamics reales |
| UsageStatsManager | Duración de sesiones y apps usadas |

Todo procesado **100% on-device** — nada sale del teléfono.

---

## Feature Extractor

Convierte señales crudas en **vectores de características por ventanas de tiempo** (p. ej. 15 s):

- Media / std de aceleración
- Velocidad de swipe
- Dwell time (tiempo de presión en pantalla)
- Timing de escritura

Los vectores se almacenan en **Room DB**, que sirve de buffer para el enrollment y los reentrenamientos.

---

## Isolation Forest

Algoritmo de **detección de anomalías de una sola clase** (one-class):

- Ideal porque no existen datos etiquetados de "intrusos" por adelantado
- Implementado **desde cero en Kotlin puro**: construcción de árboles de aislamiento, path length y normalización del score de anomalía
- **Enrollment**: calibra el baseline del owner durante un periodo inicial de uso normal
- **WorkManager**: reentrenamiento periódico con ventana deslizante de datos recientes (aprendizaje continuo simulado)

---

## Arquitectura del sistema

**Figura 1.** Diagrama de arquitectura — ver `pattern_guard_diagram.png` en esta misma carpeta.

---

## Datos y validación

**No existe dataset público** de "owner vs. intruso" genérico — el problema es intrínsecamente personal.

- **Datos propios**: el enrollment genera el dataset real de entrenamiento del owner (touch, sensores, typing, sesiones)
- **HMOG** (Hand Movement, Orientation and Grasp): dataset público con múltiples sujetos para prototipar el Isolation Forest en Python antes de portarlo a Kotlin
- **Split**: enrollment inicial → train (árboles) → validation (umbral) → test con "intruso" simulado (otra persona usando el dispositivo)

---

## Experimentos preliminares

- Comparar **tamaños de ventana temporal** y su efecto en la calidad de las features
- Validar el Isolation Forest en **Python** sobre el mismo conjunto de features antes del port a Kotlin
- Probar distintos tamaños de **ventana deslizante** para el reentrenamiento y su impacto en la estabilidad del baseline
- Medir **consumo de batería y CPU** del ForegroundService y AccessibilityService en uso continuo

---

## Métricas de éxito

- **Falsos positivos** < 5%: no bloquear/alertar al owner legítimo en uso normal
- **Recall**: detectar a un intruso simulado dentro de los primeros **1–2 minutos** de uso
- **Rendimiento**: consumo de batería/CPU aceptable para uso diario
- **Usabilidad**: tiempo de calibración razonable, sin fricción excesiva

Métricas de evaluación: **EER, FAR, FRR** sobre el dataset HMOG.

---

# ¡Gracias!

## Preguntas
