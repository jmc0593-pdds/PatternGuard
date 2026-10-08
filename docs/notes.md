# Services
Foreground Services: Este servicio se ejecutará en segundo plano y no se cierra a pesar de que la app se cierre.

Background Services: Este servicio se ejecutará en segundo plano y se cierra cuando la app se cierre.

Bound Service: Entiendo que es un componente extra que permite que otros componentes de la app se conecten a él. 

Started Service: Se inicia con `startService()` y corre independientemente del componente que lo lanzó. No ofrece comunicación directa; se ejecuta hasta que se llama `stopSelf()` o `stopService()`.

**Aclaración: started/bound y foreground/background no son excluyentes.** Son dos dimensiones diferentes:

| Dimensión | Opciones | Qué indica |
|---|---|---|
| Forma de inicio | `Started` vs `Bound` | Cómo se crea y se comunica con el service. |
| Prioridad | `Foreground` vs `Background` | Si el sistema le da prioridad alta y exige una notificación permanente. |

Ejemplos de combinaciones:
- **Started + Background**: tarea en segundo plano, muy restringida desde Android 8.
- **Started + Foreground**: tarea larga con notificación, p. ej. reproducción de música.
- **Bound + Background**: service que expone una API a una activity mientras dura la vinculación.
- **Bound + Foreground**: menos común, pero posible si se llama a `startForeground()`.

# APIs del framework de Android
El framework de Android es el conjunto de clases, componentes y reglas que permiten construir una app nativa. Sus APIs más importantes son:

- **`Activity`**: representa una pantalla con interfaz de usuario y maneja el ciclo de vida visible de la app. Es el punto de entrada principal para el usuario: muestra layouts, responde a eventos de toque y coordina la navegación entre pantallas. Cada `Activity` debe declararse en el `AndroidManifest.xml`.

- **`Service`**: componente que ejecuta operaciones de larga duración en segundo plano sin una interfaz visual. Se usa para tareas como reproducción de música, sincronización de datos o procesamiento continuo. Puede ser iniciado (`startService`) o vinculado (`bindService`).

- **`BroadcastReceiver`**: escucha eventos del sistema o de otras apps, como cambios de conectividad, batería baja, reinicio del dispositivo o notificaciones personalizadas. Se declara en el manifiesto o dinámicamente en código, y responde recibiendo `Intent`s.

- **`ContentProvider`**: mecanismo para compartir datos entre aplicaciones de forma segura y controlada. Expone datos a través de URIs y permite operaciones CRUD (`query`, `insert`, `update`, `delete`). Es la base del acceso a contactos, calendario, medios y bases de datos compartidas.

- **`Fragment`**: porción reutilizable de interfaz y lógica que puede incrustarse dentro de una `Activity`. Permite construir interfaces adaptables para diferentes tamaños de pantalla y reutilizar secciones de UI. Tiene su propio ciclo de vida, pero depende de la `Activity` que lo hospeda.

- **`Intent`**: mensaje asíncrono que sirve para iniciar componentes (`Activity`, `Service`, `BroadcastReceiver`) o enviar información entre ellos. Puede ser explícito (indica la clase destino) o implícito (declara una acción genérica, como abrir una URL o compartir texto).

- **`View` / `ViewGroup`**: clases base de la interfaz gráfica. `View` representa un elemento visual individual (botón, texto, imagen). `ViewGroup` es un contenedor que organiza varios `View`s (`LinearLayout`, `ConstraintLayout`, `RecyclerView`). Todo lo que se dibuja en pantalla deriva de `View`.

- **`Context`**: interfaz fundamental que proporciona acceso a recursos de la app (`Resources`), servicios del sistema (`getSystemService`), bases de datos, preferencias compartidas y la información del entorno de ejecución. `Activity`, `Service` y `Application` son subclases de `Context`.

- **`Application`**: clase que representa el estado global de la app. Se instancia antes que cualquier `Activity` o `Service` y se usa para inicializar bibliotecas, estados compartidos o configuraciones globales. Es opcional, pero útil para lógica de aplicación transversal.

- **`Resources`**: acceso a recursos declarados en la carpeta `res/`, como layouts (`R.layout`), cadenas de texto (`R.string`), imágenes (`R.drawable`), colores (`R.color`) y valores de dimensión. Permite externalizar configuraciones y adaptar la app a diferentes idiomas, tamaños de pantalla y densidades.

- **`AndroidManifest.xml`**: archivo XML obligatorio que describe la estructura de la app: declara componentes, permisos, la versión mínima del SDK, características del hardware y la configuración general. Sin registrar aquí un componente, el sistema no podrá iniciarlo.

- **`SharedPreferences`**: API de almacenamiento persistente clave-valor. Es ideal para guardar configuraciones pequeñas y preferencias del usuario (modo oscuro, token de sesión, opciones de la app). Los datos se conservan entre reinicios del dispositivo.

- **`Handler` / `Looper`**: mecanismo de comunicación entre hilos. Un `Handler` permite enviar y procesar mensajes o tareas asociadas a un `Looper`, normalmente el hilo principal (UI thread). Se usa para actualizar la UI desde hilos secundarios sin bloquearla.

- **`SQLiteDatabase` / `Room`**: APIs para persistencia local de datos. `SQLiteDatabase` ofrece acceso directo a la base de datos SQLite del sistema. `Room` es una capa de abstracción recomendada que simplifica consultas, relaciones y el mantenimiento del esquema.


# Services de Android (SensorManager, AccessibilityService, UsageStatsManager)
 
- **`SensorManager`**: servicio del sistema que permite acceder a los sensores físicos del dispositivo. Proporciona una lista de los sensores disponibles, permite registrar listeners para recibir lecturas en tiempo real y ofrece información sobre cada sensor (nombre, tipo, resolución, rango, consumo de energía, etc.). Entre los sensores comunes se encuentran el acelerómetro (`TYPE_ACCELEROMETER`), el giroscopio (`TYPE_GYROSCOPE`), el campo magnético (`TYPE_MAGNETIC_FIELD`), la luz ambiental (`TYPE_LIGHT`), la proximidad (`TYPE_PROXIMITY`) y el contador de pasos (`TYPE_STEP_COUNTER`). Los datos llegan a través del callback `onSensorChanged()` de un `SensorEventListener`. No requiere permisos especiales en el manifiesto para la mayoría de los sensores, aunque algunos (como el contador de pasos) sí pueden necesitar permiso específico.

- **`AccessibilityService`**: servicio del sistema que permite a una app interactuar con la interfaz de otras aplicaciones en nombre del usuario. Fue diseñado originalmente para ayudar a personas con discapacidades (lectores de pantalla, navegación por voz), pero sus capacidades lo hacen muy poderoso: puede leer el contenido visible de la UI de otras apps (textos, jerarquía de `AccessibilityNodeInfo`, nombre del paquete), escuchar `AccessibilityEvent`s cuando cambian las pantallas, y ejecutar acciones como clics, scrolls o escritura de texto. Requiere que el usuario lo habilite manualmente en Configuración → Accesibilidad, declaración en el `AndroidManifest.xml` y un archivo XML de configuración. Limitaciones: no puede leer contraseñas ni contenido protegido con `FLAG_SECURE`, no accede a datos privados internos de otras apps, y Google Play restringe su publicación a apps cuyo propósito principal sea la accesibilidad.

- **`UsageStatsManager`**: servicio del sistema que permite consultar estadísticas de uso de las apps instaladas en el dispositivo. Requiere el permiso especial `PACKAGE_USAGE_STATS`, que el usuario debe habilitar manualmente en Configuración → Seguridad → Aplicaciones con acceso a uso.

  **Datos disponibles:**

  - **`UsageStats`** — estadísticas agregadas por app:
    - `packageName`: nombre del paquete.
    - `firstTimeStamp` / `lastTimeStamp`: primer y último uso en el intervalo consultado.
    - `lastTimeUsed`: timestamp de la última vez que se usó.
    - `totalTimeInForeground`: tiempo total en primer plano (milisegundos).
    - `totalTimeVisible` (API 29+): tiempo total que fue visible al usuario.
    - `totalTimeForegroundServiceUsed` (API 26+): tiempo en foreground service.
    - `appLaunchCount` (API 29+): número de veces que se lanzó.

  - **`UsageEvents`** — eventos detallados con:
    - `packageName`: app involucrada.
    - `className`: nombre de la `Activity`.
    - `timeStamp`: cuándo ocurrió.
    - `eventType`: tipo de evento.
    - `configuration`: configuración del dispositivo en ese momento.

  - **Tipos de evento comunes** (`UsageEvents.Event`):
    - `MOVE_TO_FOREGROUND` / `MOVE_TO_BACKGROUND`: la app pasa a primer/segundo plano.
    - `ACTIVITY_RESUMED` / `ACTIVITY_PAUSED` / `ACTIVITY_STOPPED` / `ACTIVITY_DESTROYED`.
    - `USER_INTERACTION`, `SYSTEM_INTERACTION`.
    - `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE`.
    - `KEYGUARD_SHOWN` / `KEYGUARD_HIDDEN`.
    - `FOREGROUND_SERVICE_START` / `FOREGROUND_SERVICE_STOP`.
    - `NOTIFICATION_SEEN`, `STANDBY_BUCKET_CHANGED`.

  - **Datos adicionales:**
    - **App standby bucket**: `ACTIVE`, `WORKING_SET`, `FREQUENT`, `RARE`, `RESTRICTED`.
    - **`isAppInactive()`**: si una app está inactiva.
    - **Estadísticas agregadas por intervalo**: día, semana, mes, año (`INTERVAL_DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`, `BEST`).

  En resumen: permite saber qué apps se usaron, cuándo, cuánto tiempo, con qué frecuencia y qué actividades estuvieron abiertas.
 