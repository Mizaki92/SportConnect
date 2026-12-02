# Documentación técnica de SportConnect

**Versión:** 1.0  
**Fecha:** 2 de diciembre de 2026  
**Proyecto:** Aplicación Android para exploración y reserva de espacios deportivos  
**Paquete base:** `com.grupo2.sportconnect`

## 1. Propósito

SportConnect es una aplicación Android académica que permite:

- explorar canchas deportivas;
- consultar disponibilidad por deporte y día;
- iniciar sesión o crear una cuenta de deportista;
- editar datos personales y preferencias deportivas;
- distinguir las cuentas demo de deportista y administrador;
- solicitar una reserva de cancha;
- consultar talleres y sesiones con cupos;
- inscribirse en una sesión gratuita o solicitar una inscripción pagada;
- crear sesiones y cerrar inscripciones con la cuenta administrativa demo;
- publicar partidas para buscar jugadores, controlar plazas y registrar participantes;
- adjuntar un comprobante ficticio y revisar su estado;
- cancelar una reserva y consultar actividades propias;
- mostrar un pase QR local para una reserva confirmada;
- consultar una agenda administrativa, registrar y corregir asistencia y cancelar actividades con motivo;
- recuperar una cuenta mediante correo o documento;
- diferenciar reservas pendientes, en revisión, confirmadas, rechazadas, vencidas y canceladas.

El alcance implementado en el repositorio es un prototipo local. La app usa Room para persistir canchas de demostración, franjas, reservas y cuentas en el dispositivo; se conserva un repositorio en memoria para pruebas unitarias. El servicio HTTP existe como contrato técnico, pero todavía no tiene una implementación de red conectada a la aplicación.

## 2. Estado actual de implementación

| Área | Estado | Evidencia principal |
|---|---|---|
| Catálogo local de canchas | Implementado con Room y datos iniciales | `RoomSportConnectRepository` |
| Búsqueda y filtros | Implementado | `SearchCourtsUseCase` |
| Validación de disponibilidad | Implementado | `IsReservationAvailableUseCase` |
| Solicitud de reserva | Implementada y persistida localmente | `RequestReservationUseCase` |
| Comprobante simulado | Selección de imagen y plazos de envío/revisión | `MyActivitiesScreen`, repositorios |
| Revisión administrativa | Aprobar o rechazar con motivo obligatorio | `ReceiptReviewScreen` |
| Mis actividades y cancelación | Implementadas localmente; marca tardías | `MyActivitiesScreen` |
| Pase QR | Generado localmente al confirmar | `ReservationWorkflowScreens`, ZXing |
| Inicio de sesión y registro | Implementados localmente; contraseña con hash y sal | `RoomSportConnectRepository` |
| Perfil y preferencias deportivas | Implementados localmente | `ProfileScreen`, `UserProfile` |
| Roles de demo | Deportista y administrador precargados; registro público solo crea deportistas | `UserRole`, `RoomSportConnectRepository` |
| Recuperación simulada | Solicitud local; no envía correo | `RequestPasswordRecoveryUseCase` |
| Catálogo y gestión básica de sesiones de taller | Implementados localmente; crear, cerrar e inscribirse | `WorkshopCatalogScreen` |
| Cupos y conflictos de espacio | Validados localmente al crear una sesión e inscribir | repositorios Room y memoria |
| Busco Equipo y aportes informativos | Publicación desde reserva confirmada, filtros, unión/salida y cierre local | `CommunityGamesScreen` |
| Agenda y asistencia administrativa | Agenda por sede/fecha, validación de QR desde imagen, asistencia manual, cierres y correcciones auditadas | `VenueAdminScreen`, `VenueAdminRepository` |
| Cancelación por sede | Cancela reservas o sesiones futuras con motivo, invalida pases y actualiza partidas ligadas | `RoomSportConnectRepository`, `InMemorySportConnectRepository` |
| Edición de capacidad y bloqueos horarios fechados | Implementada localmente; bloquea reservas y sesiones, cancela actividades afectadas e invalida pases | `VenueAdminScreen`, Room y repositorio en memoria |
| Restricciones por inasistencia y recálculo por corrección | Implementadas localmente; el repositorio calcula la ventana a partir de asistencias auditadas | Room y repositorio en memoria |
| Alta/edición de canchas y franjas, asignación de sedes | Pendiente | administración de catálogo y asignaciones aún no están cubiertas |
| Interfaz con Jetpack Compose | Implementada | paquetes `ui` y `ui.theme` |
| Contrato de backend HTTP | Definido, sin cliente concreto | `SportConnectApiService` |
| Repositorio API | Definido | `ApiCourtRepository` y `ApiAuthRepository` |
| Persistencia de cuentas, catálogo, reservas, talleres, partidas, asistencia y bloqueos | Implementada | Room/SQLite |
| Servicios externos de autenticación | Pendiente | no hay backend ni proveedor configurado |
| Asignación de administradores a sedes y gestión de espacios/horarios | Pendientes | el administrador demo ve todas las sedes locales |
| Restricciones automáticas por inasistencia | Implementadas localmente | dos ausencias válidas en 30 días bloquean nuevas reservas e inscripciones por siete días |

## 3. Arquitectura

El proyecto aplica una separación por capas basada en interfaces de repositorio:

```text
MainActivity
    |
    v
UI Compose -----------------> Casos de uso
                                   |
                                   v
                            Repositorios
                         /              \
                        v                v
          RoomSportConnectRepository    API repositories
                        \                /
                         v              v
                  Room/SQLite local   Backend HTTP futuro
```

### 3.1. Capa de presentación

`MainActivity` configura el tema, crea el contenedor de dependencias y mantiene el destino de navegación en estado Compose.

Las pantallas son funciones composables:

- `LoginScreen`: inicio de sesión y acceso como visitante.
- `RegisterScreen`: registro de deportista.
- `RecoveryScreen`: selección de recuperación por correo o DNI.
- `ExploreScreen`: consulta y filtrado del catálogo.
- `CourtDetailScreen`: detalle, selección de día/franja y solicitud.
- `WorkshopCatalogScreen`: catálogo, inscripción y formulario administrativo para crear o cerrar sesiones.
- `CommunityGamesScreen`: exploración filtrable, publicación, inscripción, salida y cierre de convocatorias.
- `ProfileScreen`: edición de nombre, teléfono, distrito, deportes y nivel por deporte.
- `MyActivitiesScreen`: reservas, talleres y resumen de partidas propias o inscritas.

La navegación es local y condicional; no utiliza Navigation Component ni un grafo de rutas.

### 3.2. Capa de dominio

La lógica independiente de Android se organiza en modelos, interfaces de repositorio y casos de uso.

Los casos de uso actuales incluyen:

- autenticación;
- registro de atleta;
- solicitud de recuperación;
- consulta de canchas;
- consulta de reservas;
- búsqueda;
- comprobación de disponibilidad;
- solicitud de reserva;
- consulta, creación, cierre e inscripción en sesiones de taller;
- publicación y gestión de partidas, participantes y aportes informativos.

Las reglas de entrada se ejecutan en los casos de uso, mientras que el detalle de almacenamiento se delega a las implementaciones de repositorio.

### 3.3. Capa de datos

Existen dos implementaciones de acceso a datos:

1. `RoomSportConnectRepository` (seleccionado por la app)

   - persiste catálogo, franjas, reservas, talleres, sesiones, partidas y participantes en Room;
   - inicializa canchas y cuentas de demostración de deportista y administrador;
   - vuelve a comprobar la disponibilidad y crea la reserva dentro de una transacción;
   - almacena sesiones e inscripciones de taller y valida cupos y conflictos con reservas de cancha;
   - crea partidas dentro de transacciones y controla las plazas, la identidad de sus participantes y la cancelación asociada a la reserva;
   - conserva rol, correo y documento al guardar el perfil;
   - guarda contraseñas con hash PBKDF2 y sal aleatoria.

2. `InMemorySportConnectRepository`

   - conserva cuentas, reservas, sesiones y partidas solo mientras la instancia vive;
   - contiene tres canchas de demostración;
   - protege el acceso concurrente con un bloqueo;
   - aplica las reglas de talleres y partidas para pruebas.

3. repositorios API

   - `ApiCourtRepository`;
   - `ApiAuthRepository`;
   - usan `SportConnectApiService` como frontera;
   - pueden sustituir al repositorio local al proporcionar una implementación HTTP real;
   - todavía no implementan talleres ni Busco Equipo; estas operaciones informan el error mediante `RepositoryException`.

El cliente HTTP no está implementado. `SportConnectApiService` es una interfaz suspendida preparada para Retrofit, Ktor o otro cliente compatible.

### 3.4. Composición de dependencias

`SportConnectContainer` crea el conjunto de repositorios y casos de uso.

- `createDemo(context)` selecciona Room y siembra datos de demostración.
- `createDemo(context)` expone credenciales locales para ambas cuentas demo en la pantalla de login.
- `createWithApi(apiService)` selecciona repositorios API.
- `InMemorySportConnectRepository` permanece disponible para pruebas unitarias.
- el contenedor expone operaciones con tipos de dominio y no expone directamente modelos de red.

## 4. Tecnologías y herramientas

### 4.1. Stack principal

| Componente | Tecnología |
|---|---|
| Lenguaje | Kotlin 2.2.10 |
| UI | Jetpack Compose |
| Diseño visual | Material 3 |
| Persistencia local | Room 2.7.2 sobre SQLite |
| Esquema local | Room versión 7, con migraciones desde versiones 1 a 6 |
| Generación de código Room | KSP |
| Compilación | Gradle Kotlin DSL 9.9.1 |
| Android Gradle Plugin | 9.5.1 |
| SDK de compilación | 37 |
| SDK mínimo | 36 |
| SDK objetivo | 37 |
| Java de compilación | 11 |
| Pruebas unitarias | JUnit 4.13.2 |
| Pruebas Compose | Compose UI Test/JUnit |
| Pruebas instrumentadas | AndroidX JUnit y Espresso |

Las librerías se centralizan en `gradle/libs.versions.toml`.

### 4.2. Dependencias relevantes

- AndroidX Core KTX;
- Activity Compose;
- Lifecycle Runtime;
- Compose BOM;
- Compose UI;
- Compose Graphics;
- Compose Material 3;
- Compose Tooling;
- Room Runtime y Room KTX;
- JUnit;
- Espresso;
- AndroidX Test.

## 5. Estructura del proyecto

```text
SportConnect/
├── app/
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/grupo2/sportconnect/
│       │   │   ├── MainActivity.kt
│       │   │   ├── SportConnectContainer.kt
│       │   │   ├── data/
│       │   │   ├── domain/
│       │   │   └── ui/
│       │   └── res/
│       ├── test/java/com/grupo2/sportconnect/
│       └── androidTest/java/com/grupo2/sportconnect/
├── gradle/
├── doc/
├── documentacion/
├── build.gradle.kts
└── settings.gradle.kts
```

### Responsabilidad de los paquetes

| Paquete | Responsabilidad |
|---|---|
| `ui` | pantallas, componentes visuales y estado de formulario |
| `ui.theme` | paleta, tipografía y tema Material 3 |
| `domain.model` | entidades y resultados del dominio |
| `domain.repository` | contratos de acceso a datos |
| `domain.usecase` | validaciones y reglas de aplicación |
| `data.repository` | implementaciones locales/API |
| `data.local` | entidades, DAO y base Room |
| `data.security` | hash local de contraseñas de demostración |
| `data.remote` | contrato del servicio HTTP |

## 6. Modelo de dominio

### 6.1. Cancha

`Court` representa una cancha publicada:

- nombre, sede y dirección;
- deporte y superficie;
- características;
- precio por hora;
- capacidad;
- condiciones;
- franjas disponibles por día.
- capacidad editable por la administración local;
- intervalos fechados bloqueados, que se consideran al consultar disponibilidad.

`SpaceBlock` registra cancha, fecha, inicio y fin, motivo y auditoría de creación/retiro. La creación se ejecuta en una transacción Room: rechaza solapamientos con bloqueos activos, cancela reservas y sesiones afectadas, invalida pases y cancela las partidas vinculadas. Retirar un bloqueo libera futuras solicitudes, pero no restaura actividades canceladas.

### 6.2. Franja horaria

`TimeSlot` contiene:

- hora de inicio en minutos;
- hora de finalización en minutos;
- estado de disponibilidad.

Los estados disponibles son `AVAILABLE`, `OCCUPIED` y `RESERVED`.

### 6.3. Reserva

`ReservationRequest` agrupa la cancha, la clave de fecha, la fecha concreta y la franja solicitada.

`ReservationStatus` admite:

- `PENDING_RECEIPT`: pendiente de comprobante;
- `IN_REVIEW`: comprobante enviado y esperando revisión;
- `CONFIRMED`: reserva confirmada;
- `REJECTED`: comprobante rechazado con motivo;
- `EXPIRED`: venció el plazo de comprobante o revisión;
- `CANCELLED`: cancelada por su titular o por la sede.

Cada reserva guarda titular, fecha de creación, plazos, referencia local del comprobante, motivo de rechazo, token del pase, marca de cancelación tardía y, si la sede la cancela, actor, fecha y motivo. Una cancha gratuita se confirma y recibe un token local; una cancha con tarifa queda pendiente de comprobante. Los estados pendientes, en revisión y confirmados retienen disponibilidad.

### 6.4. Registro de atleta

`AthleteRegistration` contiene nombres, documento, teléfono, correo, distrito, contraseña, confirmación y aceptación de términos.

La validación exige:

- nombres y apellidos no vacíos;
- documento numérico de al menos ocho dígitos;
- teléfono con al menos siete dígitos;
- correo válido;
- distrito no vacío;
- contraseña de al menos ocho caracteres con al menos un número;
- confirmación idéntica;
- términos aceptados.

Los resultados pueden ser `CREATED`, `INVALID_DATA` o `ACCOUNT_ALREADY_REGISTERED` (correo o documento duplicado).

`UserProfile` agrega rol y preferencias deportivas (`SportProfile` y `SportLevel`). La pantalla permite editar nombre, apellido, teléfono, distrito y deportes/nivel; correo, documento y rol son de solo lectura. El registro público siempre crea un deportista. El administrador existe únicamente como cuenta de demostración precargada.

### 6.5. Taller y sesión

`Workshop` contiene nombre, deporte, descripción, nivel, requisitos, instructor e importe por participante. `WorkshopSession` programa el taller en un espacio, fecha y horario, con capacidad y estado (`OPEN`, `CLOSED` o `CANCELLED`). Las inscripciones se guardan como actividades en la tabla de reservas para reutilizar titular, estados, comprobantes, cancelación y pase. Las sesiones gratuitas confirman la inscripción; las pagadas comienzan pendientes de comprobante. Una cancelación administrativa conserva actor, fecha y motivo en la sesión y en las inscripciones afectadas.

### 6.6. Partida de Busco Equipo

`CommunityGame` vincula una convocatoria a una reserva de cancha confirmada. Hereda de esa reserva el espacio y el horario, y almacena nivel, descripción, cantidad de amigos confirmados, plazas abiertas, aporte fijo y estado (`OPEN`, `CLOSED` o `CANCELLED`). Los participantes que se unen desde la app se almacenan aparte, con su estado de membresía. El organizador y los amigos confirmados cuentan junto con las plazas publicadas al validar que no se supere la capacidad actual de la cancha. Si la administración reduce la capacidad, las plazas visibles se recalculan y la operación de unión vuelve a comprobar el límite dentro de la transacción.

El importe de aporte es solo informativo: no se modifica después de publicar, no se cobran aportes y no se registran deudas.

### 6.7. Asistencia y auditoría administrativa

`AttendanceRecordEntity` guarda una fila por reserva/inscripción y deportista, con estado (`PRESENT` o `ABSENT`), método (`QR`, `MANUAL`, `ACTIVITY_CLOSED` o `CORRECTION`), instante, administrador y motivo. `AttendanceAuditEntity` conserva cada llegada, cierre o corrección para consulta histórica.

Una llegada QR se resuelve localmente por el token asociado a la reserva o inscripción. El pase debe corresponder a la sede seleccionada, seguir confirmado y estar dentro de la ventana local de validación (desde dos horas antes del inicio hasta el fin de la actividad); un registro existente impide reutilizarlo. El lector procesa una imagen seleccionada por el sistema, no usa cámara en vivo ni servidor.

El cierre administrativo después del fin registra como ausentes a los responsables de reservas y a inscritos confirmados en talleres que no tengan llegada. También registra a los jugadores de Busco Equipo identificados en la lista, pero estos registros no activan sanciones individuales. Las correcciones requieren motivo y agregan una fila de auditoría; no borran el evento anterior.

## 7. Flujos técnicos

### 7.1. Inicio de aplicación

1. Android inicia `MainActivity`.
2. `enableEdgeToEdge()` habilita una presentación a borde.
3. `SportConnectTheme` aplica el tema visual.
4. `SportConnectContainer.createDemo(context)` prepara el repositorio Room.
5. el destino inicial se establece como `explore`.
6. `ExploreScreen` solicita canchas y reservas; Room carga y persiste el catálogo inicial si la base está vacía.

### 7.2. Exploración

1. `ExploreScreen` solicita `GetCourtsUseCase`.
2. `SearchCourtsUseCase` aplica texto, deporte y día.
3. el resultado se presenta como tarjetas en una lista Compose.
4. el usuario puede abrir el detalle de una cancha.

### 7.3. Registro e inicio de sesión

1. la pantalla recoge los datos o credenciales.
2. el caso de uso valida formato y reglas básicas.
3. el repositorio normaliza el correo y verifica el hash PBKDF2 almacenado en Room.
4. el caso de uso devuelve resultado y perfil autenticado; el rol no se acepta desde un campo del formulario.
5. la sesión vive en memoria durante la ejecución de la app y permite abrir el perfil o cerrar sesión.

### 7.4. Perfil

1. el perfil se carga por correo autenticado desde Room;
2. el usuario puede editar datos básicos y una lista de deportes con nivel;
3. el caso de uso valida campos, teléfono y deportes duplicados;
4. el repositorio actualiza los campos editables y reemplaza las preferencias en una transacción;
5. el repositorio conserva el rol, el correo y el documento existentes, aunque el objeto recibido contenga valores distintos.

### 7.5. Solicitud de reserva

1. `CourtDetailScreen` permite seleccionar fecha y franja.
2. `IsReservationAvailableUseCase` verifica que:
   - la franja sea realmente disponible;
   - no exista una reserva activa que se solape;
   - la fecha coincida.
3. al confirmar, `RequestReservationUseCase` delega al repositorio.
4. se requiere una cuenta local existente y una actividad futura;
5. el repositorio vuelve a verificar disponibilidad dentro de una transacción Room;
6. se crea la reserva con el correo del titular y el estado inicial apropiado.

La comprobación local no reemplaza una validación concurrente del servidor en una implementación real.

### 7.6. Comprobante y revisión

1. En “Mis actividades”, el titular selecciona una imagen mediante el selector del sistema.
2. Android conserva el permiso de lectura de la URI y Room guarda la referencia local.
3. La solicitud debe recibir el comprobante antes del menor entre 30 minutos desde su creación y el inicio de la actividad.
4. Al enviarlo, comienza el plazo de revisión: el menor entre dos horas y el inicio de la actividad.
5. El administrador demo consulta la cola, visualiza la imagen y aprueba o rechaza; el rechazo exige motivo.
6. La aprobación confirma y crea un token QR; el rechazo o vencimiento libera la franja.

Los vencimientos se aplican al consultar o modificar reservas; no hay un proceso en segundo plano ni sincronización entre dispositivos.

### 7.7. Actividades propias, cancelación y pase

“Mis actividades” lista las reservas de la cuenta autenticada. El titular puede cancelar estados activos antes del inicio; las cancelaciones dentro de las últimas dos horas se registran como tardías y anulan el token local. El pase QR se dibuja desde el token alfanumérico, queda disponible mientras el estado siga confirmado y se muestra en el mismo dispositivo.

La demo valida el QR localmente al seleccionar una imagen en el dispositivo administrativo. Sin backend, otro dispositivo no comparte el estado de uso; no hay lector de cámara en vivo ni validación distribuida.

### 7.8. Talleres y sesiones

1. `WorkshopCatalogScreen` consulta sesiones futuras y muestra espacio, horario, importe, estado y cupos disponibles.
2. Un deportista autenticado puede inscribirse si la sesión sigue abierta y tiene capacidad.
3. Las inscripciones activas ocupan un cupo; las canceladas, rechazadas o vencidas lo liberan.
4. Una sesión gratuita confirma la inscripción y genera un pase local; una sesión pagada usa el flujo existente de comprobante y revisión.
5. El administrador demo puede crear una sesión y cerrar sus inscripciones. Cerrar una sesión no libera el espacio; solo cancelar la sesión deja de ocuparlo.
6. La creación comprueba solapamientos con reservas y otras sesiones del mismo espacio.

### 7.9. Administración de sede y asistencia

1. `VenueAdminScreen` carga la agenda, las sesiones y el historial de asistencia para la cuenta administrativa.
2. Se puede filtrar por sede sembrada y por hoy/todas las fechas; la revisión de comprobantes queda accesible desde el panel.
3. “Leer QR de imagen” permite elegir una captura/imagen del pase. El repositorio comprueba token, sede seleccionada, estado confirmado, ventana de uso y que no exista una llegada previa.
4. El administrador puede registrar una llegada individual desde la lista autorizada con motivo. Las correcciones requieren motivo y se guardan en `attendance_audit` con actor e instante.
5. Después del fin de la actividad, cerrar asistencia marca como ausentes los responsables/inscritos confirmados sin llegada. Dos ausencias válidas confirmadas dentro de 30 días restringen reservas, inscripciones de talleres y uniones a partidas por siete días desde la segunda confirmación. Las ausencias de participantes de Busco Equipo no generan sanciones; tampoco se sanciona al responsable de una cancha si algún asistente utilizó la reserva.
6. La sede puede cancelar una reserva o sesión futura con motivo. El cambio conserva actor e instante, invalida pases, cancela inscripciones de la sesión y cancela la partida vinculada a la reserva de cancha.

Las restricciones se derivan de las filas actuales de asistencia, por lo que una corrección auditada recalcula su vigencia sin mantener un contador duplicado. El vencimiento se calcula desde la confirmación que completa el umbral; consultar nuevamente las mismas incidencias no reinicia el plazo. La lectura es desde imágenes del sistema, no desde cámara en vivo. La validación y el estado de pase son locales al dispositivo: sin backend no hay comprobación distribuida ni sincronización entre administradores.

### 7.10. Busco Equipo y aportes

1. Un deportista selecciona una de sus reservas de cancha confirmadas y futuras.
2. Al publicar define nivel, descripción, amigos ya confirmados, plazas abiertas y aporte fijo por persona.
3. La publicación valida titularidad, capacidad total y que no exista otra partida para esa reserva.
4. Otros deportistas pueden filtrar por deporte y texto, unirse sin aprobación si hay plazas o salir antes del inicio.
5. El organizador puede cerrar la convocatoria; los participantes existentes se conservan y la reserva de cancha permanece confirmada.
6. Cancelar la reserva cancela la partida y marca como canceladas las membresías activas.
7. “Mis actividades” muestra el estado, el lugar, la fecha y el aporte informado; “Mis partidas” permite gestionar la convocatoria.

Los aportes se acuerdan y cobran fuera de la app. No hay integración de pagos, chat ni notificaciones.

### 7.11. Recuperación

El prototipo acepta correo o documento y registra localmente la solicitud si la cuenta existe. No envía correo, no genera enlaces reales ni permite establecer una nueva contraseña.

## 8. Reglas de reserva actuales

- una franja ocupada o reservada en el catálogo no puede solicitarse;
- solo reservas de la misma cancha, fecha y horario solapado retienen disponibilidad;
- una reserva en otra fecha no bloquea la franja actual;
- las solicitudes repetidas para la misma franja son rechazadas;
- una cancha gratuita se confirma automáticamente;
- una cancha con importe queda pendiente de comprobante;
- el comprobante vence a los 30 minutos o al inicio, lo que ocurra primero;
- la revisión vence a las dos horas desde el envío o al inicio, lo que ocurra primero;
- cancelar antes del inicio libera disponibilidad; dentro de las últimas dos horas queda marcada como tardía;
- la disponibilidad se consulta al abrir la pantalla y se vuelve a validar al solicitar.
- las inscripciones activas ocupan cupos de la sesión; las sesiones cerradas continúan ocupando su espacio;
- talleres y reservas de cancha comparten la comprobación de conflictos por espacio y horario.
- solo el titular de una reserva confirmada y futura puede publicar una partida vinculada;
- el organizador, los amigos confirmados y las plazas abiertas no pueden exceder la capacidad de la cancha;
- las plazas de jugadores inscritos desde la app son únicas; salir antes del inicio libera el lugar;
- cerrar la convocatoria no cancela la reserva; cancelar la reserva cancela la partida;
- el aporte por persona queda fijo y es informativo, sin cobros ni deudas en la app.

## 9. Contrato HTTP preparado

`SportConnectApiService` define las operaciones siguientes:

```kotlin
suspend fun getCourts(): List<Court>
suspend fun getReservations(): List<Reservation>
suspend fun requestReservation(request: ReservationRequest, ownerEmail: String): Boolean
suspend fun authenticate(email: String, password: String): UserProfile?
suspend fun registerAthlete(registration: AthleteRegistration): Boolean
suspend fun getProfile(email: String): UserProfile?
suspend fun updateProfile(profile: UserProfile): Boolean
suspend fun requestPasswordRecovery(request: PasswordRecoveryRequest)
```

Cada implementación debería traducir errores de transporte y respuesta a `RepositoryException`, con un mensaje seguro apto para la interfaz.

Antes de una integración real se debe añadir:

- autenticación con tokens;
- políticas de reintento e idempotencia;
- DTO propios separados de los modelos del dominio;
- serialización JSON;
- manejo de tiempo de espera;
- TLS/HTTPS;
- recuperación ante pérdida de conexión;
- persistencia local opcional.

## 10. Seguridad y privacidad

La implementación actual usa datos ficticios. Aun así, se deben considerar las siguientes líneas:

- no usar contraseñas de demostración fuera del entorno local;
- no guardar credenciales en código para una versión productiva;
- Room guarda contraseñas con PBKDF2-HMAC-SHA256 y sal aleatoria; esta protección local no reemplaza autenticación ni almacenamiento del lado servidor;
- la cuenta administrativa es una credencial de demo visible en el login; su rol no es una frontera de seguridad y deberá validarse en un servidor en un producto real;
- nunca incluir secretos de PostgreSQL o credenciales de API en el APK;
- usar HTTPS en integraciones reales;
- almacenar tokens en almacenamiento seguro;
- evitar información personal innecesaria en QR y logs;
- validar permisos en el servidor;
- no confiar únicamente en controles ocultos de Compose.

`local.properties` contiene configuración local y no debe versionarse ni distribuirse.

## 11. Configuración y ejecución

### Requisitos

- Android Studio actualizado;
- JDK 25 completo compatible con la configuración del proyecto;
- Android SDK 37;
- dispositivo o emulador con API 36 o superior.

### Apertura

1. abrir el directorio raíz en Android Studio;
2. sincronizar Gradle;
3. seleccionar el módulo `app`;
4. ejecutar `MainActivity` o la configuración `app`.

### Compilación desde terminal

En Windows:

```bat
gradlew.bat assembleDebug
```

Ejecución de pruebas locales:

```bat
gradlew.bat testDebugUnitTest
```

Ejecución de pruebas instrumentadas desde un emulador/dispositivo:

```bat
gradlew.bat connectedDebugAndroidTest
```

La verificación local se ejecutó con el JDK completo incluido en Android Studio. En este entorno fue necesario proporcionar explícitamente `org.gradle.java.home`, porque el JDK 25 detectado automáticamente desde otra extensión no incluía `jlink`.

## 12. Pruebas

### Pruebas unitarias existentes

| Clase | Cobertura |
|---|---|
| `AuthUseCasesTest` | inicio de sesión por rol, registro duplicado, perfil y recuperación |
| `ReservationRulesTest` | disponibilidad por cancha/estado, duplicados, vencimiento, comprobante, revisión y cancelación |
| `WorkshopRulesTest` | cupos, duplicados, liberación de plazas, pago y autorización |
| `CommunityGameRulesTest` | titularidad de publicación, capacidad, duplicados, salida, cierre y cancelación vinculada |
| `VenueAdministrationRulesTest` | autorización administrativa, QR de un solo uso, lista/asistencia manual, cierre, corrección auditada, cancelaciones y restricciones por inasistencia |
| `ExploreScreenTest` | búsqueda, filtros por deporte y filtros por día |
| `LocalPasswordHasherTest` | sal única y verificación de contraseña local |
| `ExampleUnitTest` | prueba básica del módulo |

`RoomSportConnectRepositoryTest` es una prueba instrumentada para verificar la siembra inicial, persistencia entre instancias, titular de reserva, roles demo, talleres, partidas, membresías, validación de QR, cancelación administrativa, bloqueos de espacio y recálculo de restricciones por asistencia. Requiere ejecutarse en un emulador o dispositivo.

Las reglas de reserva verifican especialmente:

- aceptación de una franja libre;
- rechazo de una franja ocupada o reservada;
- que una reserva activa solo bloquee la misma cancha y un horario solapado;
- separación por fechas;
- rechazo de solicitudes duplicadas;

### Cobertura pendiente

Se recomienda incorporar pruebas para:

- mensajes y estados de error de API;
- rotación de orientación;
- restauración del estado de Compose;
- dobles solicitudes concurrentes en Room para la última disponibilidad;
- altas concurrentes a la última plaza de una partida;
- revisión, vencimiento y cancelación de reservas;
- cierre y corrección de asistencia en Room;
- migración Room 5→6 sobre una base existente;
- migración Room 6→7 sobre una base existente;
- migración Room 4→5 sobre una base existente;
- autenticación y autorización;
- pruebas de pantalla en API mínima y objetivo;
- integración end-to-end con backend.

## 13. Limitaciones conocidas

- las canchas, franjas, cuentas, reservas y sesiones actuales permanecen en Room; desinstalar o borrar datos de la app elimina esa información;
- perfiles, deportes y niveles ya se guardan localmente, pero no hay recuperación real de contraseña ni sesión persistente;
- la revisión de comprobantes solo está disponible para la cuenta administrativa precargada; no existe administración de sedes;
- los talleres y sus inscripciones locales no cuentan con API ni sincronización entre dispositivos;
- Busco Equipo y los aportes son locales; no hay pagos, chat, notificaciones ni sincronización entre dispositivos;
- la agenda, asistencia local, QR por imagen, cancelaciones administrativas e historial básico están implementados en el dispositivo;
- el lector no usa cámara en vivo y el consumo de un pase no se sincroniza entre dispositivos;
- las restricciones por inasistencia y su recálculo están implementados en el almacenamiento local; no se sincronizan entre dispositivos ni están respaldados por un backend;
- no se pueden crear/editar sedes, canchas o franjas, ni asignar administradores a sedes desde la app; la capacidad y los bloqueos fechados sí se administran localmente;
- no existe backend real;
- la cuenta de demostración es local y no equivale a autenticación segura entre dispositivos;
- no se envían correos de recuperación;
- la URI del comprobante se conserva localmente; el archivo original depende de que Android mantenga accesible su proveedor;
- el pase QR es una demostración local y no se valida contra una fuente central;
- el panel administrativo no administra asignaciones de sede, espacios, horarios ni bloqueos;
- no hay notificaciones;
- no hay pagos reales;
- no existe control de concurrencia distribuido;
- la sesión no persiste ni contiene un token.

Estas limitaciones deben presentarse claramente en demostraciones públicas.

## 14. Evolución recomendada

La demo se completará primero sin backend:

1. gestionar el catálogo de canchas y franjas y asignar administradores a sedes;
2. ampliar pruebas de migración Room 6→7, filtros y recorridos UI;
3. considerar backend/API solo después de disponer de contrato y tiempo.

Se recomienda usar ViewModels o un equivalente de estado Compose cuando se incorporen operaciones mayores. Un ViewModel permitiría conservar mejor el estado fuera de las propias funciones composables y facilitaría pruebas.
