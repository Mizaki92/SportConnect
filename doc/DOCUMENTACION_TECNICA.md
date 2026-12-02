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
- solicitar una reserva de cancha;
- recuperar una cuenta mediante correo o documento;
- diferenciar reservas gratuitas, pendientes de comprobante y confirmadas.

El alcance implementado en el repositorio es un prototipo local. La app usa Room para persistir canchas de demostración, franjas, reservas y cuentas en el dispositivo; se conserva un repositorio en memoria para pruebas unitarias. El servicio HTTP existe como contrato técnico, pero todavía no tiene una implementación de red conectada a la aplicación.

## 2. Estado actual de implementación

| Área | Estado | Evidencia principal |
|---|---|---|
| Catálogo local de canchas | Implementado con Room y datos iniciales | `RoomSportConnectRepository` |
| Búsqueda y filtros | Implementado | `SearchCourtsUseCase` |
| Validación de disponibilidad | Implementado | `IsReservationAvailableUseCase` |
| Solicitud de reserva | Implementada y persistida localmente | `RequestReservationUseCase` |
| Inicio de sesión y registro | Implementados localmente; contraseña con hash y sal | `RoomSportConnectRepository` |
| Recuperación simulada | Solicitud local; no envía correo | `RequestPasswordRecoveryUseCase` |
| Interfaz con Jetpack Compose | Implementada | paquetes `ui` y `ui.theme` |
| Contrato de backend HTTP | Definido, sin cliente concreto | `SportConnectApiService` |
| Repositorio API | Definido | `ApiCourtRepository` y `ApiAuthRepository` |
| Persistencia de cuenta, catálogo y reservas | Implementada | Room/SQLite |
| Servicios externos de autenticación | Pendiente | no hay backend ni proveedor configurado |
| QR, talleres, partidas y administración | Fuera del prototipo actual | están previstos en la especificación funcional |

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
- solicitud de reserva.

Las reglas de entrada se ejecutan en los casos de uso, mientras que el detalle de almacenamiento se delega a las implementaciones de repositorio.

### 3.3. Capa de datos

Existen dos implementaciones de acceso a datos:

1. `RoomSportConnectRepository` (seleccionado por la app)

   - persiste el catálogo de demostración, las reservas y las cuentas en Room;
   - inicializa canchas y cuenta de demostración la primera vez que se consulta;
   - vuelve a comprobar la disponibilidad y crea la reserva dentro de una transacción;
   - guarda contraseñas con hash PBKDF2 y sal aleatoria.

2. `InMemorySportConnectRepository`

   - conserva cuentas y reservas solo mientras la instancia vive;
   - contiene tres canchas de demostración;
   - protege el acceso concurrente con un bloqueo;
   - se usa para pruebas y como implementación ligera de demostración.

3. repositorios API

   - `ApiCourtRepository`;
   - `ApiAuthRepository`;
   - usan `SportConnectApiService` como frontera;
   - pueden sustituir al repositorio local al proporcionar una implementación HTTP real.

El cliente HTTP no está implementado. `SportConnectApiService` es una interfaz suspendida preparada para Retrofit, Ktor o otro cliente compatible.

### 3.4. Composición de dependencias

`SportConnectContainer` crea el conjunto de repositorios y casos de uso.

- `createDemo(context)` selecciona Room y siembra datos de demostración.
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
- `CONFIRMED`: reserva confirmada.

Una cancha gratuita se crea como confirmada. Una cancha con tarifa se crea como pendiente de comprobante.

### 6.4. Registro de atleta

`AthleteRegistration` contiene nombres, documento, teléfono, correo, distrito, contraseña, confirmación y aceptación de términos.

La validación exige:

- nombres y apellidos no vacíos;
- documento numérico de al menos ocho dígitos;
- teléfono no vacío;
- correo válido;
- distrito no vacío;
- contraseña de al menos ocho caracteres con al menos un número;
- confirmación idéntica;
- términos aceptados.

Los resultados pueden ser `CREATED`, `INVALID_DATA` o `EMAIL_ALREADY_REGISTERED`.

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
3. el repositorio normaliza el correo y consulta o actualiza la tabla local; las contraseñas no se guardan en texto plano en Room.
4. el caso de uso devuelve un resultado enum.
5. la pantalla presenta el mensaje correspondiente.

### 7.4. Solicitud de reserva

1. `CourtDetailScreen` permite seleccionar fecha y franja.
2. `IsReservationAvailableUseCase` verifica que:
   - la franja sea realmente disponible;
   - no exista una reserva activa que se solape;
   - la fecha coincida.
3. al confirmar, `RequestReservationUseCase` delega al repositorio.
4. el repositorio vuelve a verificar disponibilidad dentro de una transacción Room.
5. se crea la reserva o se rechaza la solicitud.

La comprobación local no reemplaza una validación concurrente del servidor en una implementación real.

### 7.5. Recuperación

El prototipo acepta correo o documento y registra localmente la solicitud si la cuenta existe. No envía correo, no genera enlaces reales ni permite establecer una nueva contraseña.

## 8. Reglas de reserva actuales

- una franja reservada, ocupada o usada por otra reserva no puede solicitarse;
- las reservas solo se consideran conflictos si tienen la misma fecha y se solapan;
- una reserva en otra fecha no bloquea la franja actual;
- las solicitudes repetidas para la misma franja son rechazadas;
- una cancha gratuita se confirma automáticamente;
- una cancha con importe queda pendiente de comprobante;
- la disponibilidad se consulta al abrir la pantalla y se vuelve a validar al solicitar.

## 9. Contrato HTTP preparado

`SportConnectApiService` define las operaciones siguientes:

```kotlin
suspend fun getCourts(): List<Court>
suspend fun getReservations(): List<Reservation>
suspend fun requestReservation(request: ReservationRequest): Boolean
suspend fun authenticate(email: String, password: String): Boolean
suspend fun registerAthlete(registration: AthleteRegistration): Boolean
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
| `AuthUseCasesTest` | inicio de sesión, registro duplicado y recuperación |
| `ReservationRulesTest` | disponibilidad, solapes, duplicados y persistencia local |
| `ExploreScreenTest` | búsqueda, filtros por deporte y filtros por día |
| `LocalPasswordHasherTest` | sal única y verificación de contraseña local |
| `ExampleUnitTest` | prueba básica del módulo |

`RoomSportConnectRepositoryTest` es una prueba instrumentada para verificar la siembra inicial, la persistencia entre instancias del repositorio y el acceso de la cuenta demo. Requiere ejecutarse en un emulador o dispositivo.

Las reglas de reserva verifican especialmente:

- aceptación de una franja libre;
- rechazo de una franja ocupada o reservada;
- bloqueo por solapamiento;
- separación por fechas;
- rechazo de solicitudes duplicadas;

### Cobertura pendiente

Se recomienda incorporar pruebas para:

- mensajes y estados de error de API;
- rotación de orientación;
- restauración del estado de Compose;
- dobles solicitudes concurrentes;
- cancelación de reservas;
- persistencia real;
- autenticación y autorización;
- pruebas de pantalla en API mínima y objetivo;
- integración end-to-end con backend.

## 13. Limitaciones conocidas

- las canchas, franjas, cuentas y reservas actuales permanecen en Room; desinstalar o borrar datos de la app elimina esa información;
- Room todavía no modela perfiles completos, talleres, comprobantes, pases, partidas, administración, asistencia ni restricciones;
- no existe backend real;
- la cuenta de demostración es local y no equivale a autenticación segura entre dispositivos;
- no se envían correos de recuperación;
- no existe comprobante de reserva;
- no existe QR;
- no se implementan talleres ni partidas comunitarias;
- no existe un panel administrativo;
- no hay notificaciones;
- no hay pagos reales;
- no existe control de concurrencia distribuido;
- la sesión no persiste ni contiene un token.

Estas limitaciones deben presentarse claramente en demostraciones públicas.

## 14. Evolución recomendada

La siguiente evolución técnica debería realizarse en este orden:

1. implementar el backend y PostgreSQL;
2. añadir DTO y cliente HTTP;
3. sustituir el repositorio en memoria por el repositorio API;
4. incorporar almacenamiento persistente seguro;
5. añadir autenticación con token;
6. implementar estados de reserva y comprobantes;
7. añadir talleres y sesiones;
8. implementar partidas comunitarias;
9. incorporar validación QR y modo sin conexión;
10. añadir panel administrativo y pruebas de autorización.

Se recomienda usar ViewModels o un equivalente de estado Compose cuando se incorporen operaciones mayores. Un ViewModel permitiría conservar mejor el estado fuera de las propias funciones composables y facilitaría pruebas.
