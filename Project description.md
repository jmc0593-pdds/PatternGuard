Facultad de Ingeniería de Sistemas Maestría en Informática y Ciencias de la Computación Posgrado en Inteligencia Artificial IA Para Aplicaciones del Mundo Real

# Proyecto Capstone

Jorge Mario Cardona Oliva - 25009590

## Título del proyecto

Reconocimiento Continuo del Usuario Principal en Android mediante Sensores y Machine Learning

## Descripción del problema

Los smartphones modernos protegen el acceso inicial mediante PIN, huella o reconocimiento facial, pero una vez desbloqueado el dispositivo, cualquier persona puede usarlo libremente hasta que se bloquee de nuevo manualmente o por tiempo de inactividad. Esto genera una ventana de exposición real: si el propietario presta el teléfono a otra persona (por ejemplo, un hermano, un hijo) o lo pierde/se lo roban mientras está desbloqueado, no existe ningún mecanismo que detecte que el usuario actual no es el dueño habitual del dispositivo.

Este proyecto busca resolver ese problema mediante autenticación continua e implícita: un sistema que, en segundo plano, analiza patrones de comportamiento del usuario (cómo toca la pantalla, cómo sostiene y mueve el teléfono, cómo escribe, cuánto tiempo usa cada app) para estimar la probabilidad de que quien está usando el dispositivo sea efectivamente su propietario.

El valor del proyecto es principalmente de seguridad y privacidad personal. Añade una capa de protección pasiva, sin fricción para el usuario legítimo, capaz de emitir alertas o bloquear el dispositivo cuando detecta un patrón de uso anómalo. Adicionalmente, tiene valor educativo relevante al combinar sensores de bajo nivel de Android, ingeniería de features de series temporales y un algoritmo de detección de anomalías de una sola clase.

## Objetivo General y Objetivos específicos

Objetivo general Desarrollar una aplicación Android capaz de estimar, en tiempo real y de forma continua, la probabilidad de que el usuario actual del dispositivo sea su propietario ("usuario principal"), utilizando señales de sensores y de comportamiento, junto con un modelo de detección de anomalías entrenado on-device.

Objetivos específicos

1. Diseñar e implementar un feature extractor que transforme señales crudas (touch, acelerómetro,

giroscopio, timing de escritura, duración de sesión, velocidad de scroll) en vectores de características por ventanas de tiempo.

2. Implementar desde cero, en Kotlin puro, el algoritmo Isolation Forest (construcción de árboles de

aislamiento, cálculo de path length y normalización a un score de anomalía).

3. Construir un flujo de enrollment/calibración que permita generar el baseline de comportamiento del

usuario principal durante un periodo inicial de uso normal.

4. Implementar un mecanismo de reentrenamiento periódico (ventana deslizante de datos recientes

mediante WorkManager) que simule el aprendizaje continuo sin requerir un algoritmo incremental real.

5. Validar el pipeline completo primero en modo MVP interno (solo señales dentro de la propia app) antes

de expandir a la captura system-wide mediante AccessibilityService y UsageStatsManager.

## Metodología / Enfoque Técnico

Enfoque Se implementará un pipeline de inferencia con un modelo entrenado on-device desde cero (no se usa transfer learning ni modelos preentrenados), dado que el problema es intrínsecamente personal: cada instalación de la

app debe aprender el comportamiento de su propio dueño, sin datos etiquetados de "intrusos" disponibles de antemano.

Algoritmo elegido Isolation Forest, un método de detección de anomalías de una sola clase (one-class).

Arquitectura del sistema

Capa de Captura de Señales ● ForegroundService (SensorManager): captura continua de acelerómetro y giroscopio. ● AccessibilityService: captura touch/scroll en todo el sistema (no solo la app). ● IME personalizado (futuro): captura typing dynamics reales. ● UsageStatsManager: duración de sesiones y apps usadas.

Feature Extractor Convierte las señales crudas en vectores de características por ventanas de tiempo (por ejemplo, media/std de aceleración, velocidad de swipe, dwell time).

Room DB Almacena localmente los vectores de features, sirviendo de buffer para el enrollment y los reentrenamientos.

Modelo de ML ● Enrollment inicial: calibra el baseline de comportamiento del owner. ● Isolation Forest: algoritmo de detección de anomalías que genera un score por muestra. ● WorkManager: reentrena el modelo periódicamente con una ventana deslizante de datos.

Reactor Evalúa el score de anomalía y dispara la acción correspondiente: notificación, bloqueo del dispositivo o log del evento.

Diagrama de arquitectura adjunto en anexos.

Entrenamiento 100% on-device. No se envían datos de sensores ni de comportamiento a ningún servidor, por razones de privacidad.

Experimentos preliminares a ejecutar ● Comparar distintos tamaños de ventana temporal (por ejemplo, 15 segundos) para el feature extractor y su efecto en la calidad de las features. ● Comparar el desempeño de Isolation Forest sobre el mismo conjunto de features, usando una implementación de referencia en Python antes de portar la lógica a Kotlin. ● Probar distintos tamaños de ventana deslizante para el reentrenamiento periódico y su impacto en la estabilidad del baseline. ● Medir el consumo de batería y CPU del ForegroundService y del AccessibilityService en uso continuo.

## Datos a Utilizar

Dado que el modelo debe aprender el comportamiento individual de cada usuario, no existe (ni tendría sentido usar) un dataset público con etiquetas de "owner vs. intruso" genérico para producción. Sin embargo, para el desarrollo y validación inicial del algoritmo se usará una combinación de datos: ● Datos propios recolectados: durante la fase de enrollment, la propia app generará el dataset de entrenamiento del owner, registrando touch events, lecturas de acelerómetro/giroscopio, timing de escritura, duración de sesión y velocidad de scroll. Este es el dataset real que usará el modelo en producción (tipo: series de tiempo / tabular, generado localmente, tamaño variable según la duración de la calibración). ● Dataset público de apoyo para prototipado del algoritmo: se explorará el uso de datasets públicos de autenticación continua por sensores móviles (por ejemplo, conjuntos tipo HMOG — Hand Movement, Orientation and Grasp — o UCI HAR) para prototipar y validar la implementación del Isolation Forest en un entorno controlado (Python) antes de portar la lógica a Kotlin, ya que estos datasets sí incluyen múltiples sujetos y permiten simular escenarios "owner vs. otro usuario". ● Split train/validation/test: para el modelo de cada usuario, se usará una porción inicial de la sesión de enrollment como train (construcción de los árboles de aislamiento), una porción posterior como validation (ajuste del umbral de anomalía) y datos de uso simulado por un "intruso" (otra persona probando el dispositivo) como test para medir falsos negativos/positivos.

## Planificación

Cronograma de 12 semanas:

Semana Tarea

1-2 Investigación de APIs de Android (SensorManager, AccessibilityService, UsageStatsManager), diseño del feature extractor y definición de estadísticas por ventana.

3-4 Prototipo del Isolation Forest en Python sobre un dataset público, para validar el enfoque antes de implementarlo en Kotlin.

5-6 Implementación del Isolation Forest en Kotlin puro (construcción de árboles, path length, normalización de score).

7 Implementación del MVP interno: captura de señales dentro de la app + Room DB como buffer local.

8 Pantalla de enrollment/calibración y primer entrenamiento del baseline del owner.

9 Implementación del reentrenamiento periódico con WorkManager y ventana deslizante.

10 Expansión a captura system-wide (AccessibilityService, UsageStatsManager), manejo de permisos.

## Resultados Esperados y Métricas de Éxito

● Precisión del modelo: tasa de falsos positivos (bloquear/alertar al owner legítimo) inferior a un umbral aceptable (por ejemplo, <5%) durante el uso normal tras la calibración inicial. ● Sensibilidad (recall): capacidad de detectar correctamente a un "intruso" simulado (otra persona usando el dispositivo) en una ventana de tiempo razonable (por ejemplo, dentro de los primeros 1-2 minutos de uso). ● Rendimiento en dispositivo: consumo de batería y CPU del servicio en segundo plano dentro de márgenes aceptables para uso diario. ● Usabilidad del enrollment: tiempo razonable de calibración inicial para que el usuario obtenga un baseline funcional, sin fricción excesiva.

## Riesgos y Alternativas

Riesgos ● Rechazo en Google Play por uso de AccessibilityService. Google Play tiene una política estricta ("Accessibility API - Permitted Use") sobre este servicio, ya que su mal uso es característico de spyware/keyloggers. Para mitigar la situación, se debe documentar explícitamente el propósito de seguridad de la app en la consola de desarrollador. ● Datos insuficientes o de baja calidad durante el enrollment. Un periodo de calibración corto o con uso atípico del owner puede generar un baseline poco representativo. Pare esto, se puede definir un tiempo mínimo de calibración y permitir recalibración manual; usar el reentrenamiento periódico para ir corrigiendo el baseline con el tiempo. ● Falsos positivos frecuentes (la app bloquea o alerta al propio dueño en situaciones normales, como cambios de contexto: usando el teléfono sentado vs. caminando). Se puede ampliar el feature extractor para capturar contexto (por ejemplo, magnitud de movimiento) y ajustar el umbral de anomalía de forma conservadora, priorizando menor fricción sobre sensibilidad máxima. ● Complejidad de implementar Isolation Forest desde cero en Kotlin dentro del tiempo disponible. ● Cómputo/batería del monitoreo continuo. El uso constante de ForegroundService y AccessibilityService puede impactar la batería. Se podría ajustar la frecuencia de muestreo de sensores y el tamaño de las ventanas de feature extraction para balancear precisión y consumo energético.

Alternativas ● Si la implementación propia resulta más costosa de lo esperado, evaluar el uso de una librería ligera de ML en Kotlin/Java (sin llegar a TensorFlow Lite) como alternativa de respaldo, manteniendo el enfoque on-device. También, de ser necesario, se podría utilizar un servicio externo que podría hacer tanto el entrenamiento inicial como el entrenamiento constante del modelo. Esto podría ser una opción por si el modelo propuesto careciera de robustez y no se quisieran utilizar recursos locales para no afectar la batería de los usuarios. ● Utilizar un autoencoder en lugar de un isolation forest.

11 Pruebas de integración end-to-end, medición de falsos positivos/negativos y consumo de batería/CPU.

12 Documentación final, pulido de UX (notificaciones/bloqueo) y preparación de la demo.

Anexos Figura 1. Diagrama de arquitectura