# Análisis de la retroalimentación

> Fecha: 2026-09-24  
> Basado en: `feedback.md` y `Project description.md`

## Resumen de la retroalimentación

La retroalimentación apunta a dos problemas metodológicos en la validación del modelo:

1. **Evaluar con un solo intruso no alcanza**.
2. **UCI HAR no sirve para autenticación**; se debe usar HMOG con métricas como EER/FAR/FRR.

Esto afecta principalmente la **validación experimental**, no la arquitectura general del proyecto.

---

## Impactos concretos en el proyecto

### 1. UCI HAR no es dataset válido para autenticación

UCI HAR etiqueta **actividades** (caminar, sentarse, subir escaleras), no **identidades de usuario**. Por eso no puede simular un escenario "dueño vs. intruso".

**Impacto:** eliminar UCI HAR de la sección de datasets de autenticación o dejarlo solo como prueba técnica de lectura de sensores, no para medir owner vs. intruso.

### 2. Debes usar HMOG como dataset de referencia

HMOG (*Hand Movement, Orientation and Grasp*) sí fue diseñado para autenticación continua en móviles: incluye datos de ~100 sujetos, sensores de movimiento y eventos táctiles, lo que se ajusta exactamente a las señales que capturas (acelerómetro, giroscopio, touch).

**Impacto:** en las semanas 3-4 del cronograma, el prototipo en Python debería entrenarse con HMOG en lugar de UCI HAR. Esto valida que Isolation Forest puede distinguir a un usuario legítimo de otros muchos.

### 3. Evaluar con un solo intruso no es suficiente

La descripción del proyecto menciona: *"datos de uso simulado por un 'intruso' (otra persona probando el dispositivo) como test"*. Con un solo intruso no se pueden calcular métricas sólidas de autenticación.

**Impacto:** diseñar un protocolo de evaluación con **múltiples impostores**. Lo estándar en autenticación es:

- **FAR** (*False Acceptance Rate*): impostor aceptado como dueño.
- **FRR** (*False Rejection Rate*): dueño rechazado como impostor.
- **EER** (*Equal Error Rate*): punto donde FAR ≈ FRR.

Con HMOG se puede usar un protocolo **uno-vs-todos**: un sujeto como usuario legítimo, el resto como impostores. En la app real, se debería grabar a varias personas usando el dispositivo.

### 4. El ajuste de umbral deja de ser arbitrario

El modelo genera un *score de anomalía*, pero el umbral para disparar alertas o bloqueos debe elegirse con base en FAR/FRR/EER, no solo probando un valor a mano.

**Impacto:** agregar un paso de calibración del umbral que encuentre el EER o un punto de operación deseado. Esto implica más código en el prototipo Python y, idealmente, una prueba equivalente en Kotlin.

### 5. El cronograma se ve afectado

Las semanas más impactadas son:

- **Semanas 3-4:** ahora incluyen descarga y limpieza de HMOG, implementación del protocolo de evaluación y cálculo de EER/FAR/FRR.
- **Semana 11:** se necesitan múltiples sujetos de prueba, no solo uno.

Puede requerirse media semana o una semana adicional solo para la parte de evaluación, pero esto evita que el proyecto se vea como una demo anecdótica.

### 6. Fortalece la defensa del proyecto

Aunque obliga a trabajar más en la validación, esta retroalimentación mejora la credibilidad: demuestra que el sistema se comporta bien no solo contra un hermano que prueba el teléfono, sino contra una población más amplia de usuarios.

---

## Ajustes recomendados

- Quitar UCI HAR como dataset de autenticación.
- Usar HMOG en el prototipo Python.
- Diseñar un protocolo de evaluación con múltiples impostores.
- Reportar FAR, FRR y EER.
- Calibrar el umbral del Isolation Forest a partir de esas métricas.
- Actualizar el cronograma para incluir esta validación más robusta.

---

## Siguientes pasos sugeridos

1. Descargar y explorar el dataset HMOG para entender su formato y variables.
2. Definir el protocolo de evaluación: ¿un sujeto genuino vs. todos los demás como impostores? ¿varias repeticiones?
3. Implementar en Python el cálculo de FAR, FRR, EER a partir del score de anomalía de Isolation Forest.
4. Actualizar `Project description.md` con el nuevo dataset y las métricas.
