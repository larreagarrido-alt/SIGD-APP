# SIGD · Sistema Integral de Gestión del Desempeño

Aplicación Android para registrar actividades, consultar reportes KPI y acompañar el bienestar del equipo. Comparte las cuentas, cargos y estados laborales del sistema web de Asistencias mediante una API PHP. El administrador revisa los reportes recibidos y decide si son válidos para el ranking.

> **Estado al 2 de diciembre de 2026:** el código compila y pasó pruebas locales. La API, el APK y el trabajo cron ya se publicaron para una prueba controlada. La [revisión actual](docs/AUDITORIA_ACTUAL_2026-12-02.md) distingue lo comprobado de las verificaciones pendientes antes de instalarlo en todo el equipo. GitHub no publica automáticamente la API ni instala el APK.

## Qué resuelve

SIGD reúne formularios por cargo, resultados, cronogramas y bienestar en una sola app. No exige crear una segunda cuenta por trabajador. Consulta Asistencias para saber su cargo, estado laboral y jornadas exigibles; así una vacación, un cambio de cargo o un día sin turno pueden reflejarse en la obligación KPI.

| Módulo | Trabajador | Administrador |
| --- | --- | --- |
| Cuenta y personal | Entra con su cuenta de Asistencias y consulta su perfil. | Consulta trabajadores según sus permisos. |
| KPI y reportes | Completa el formulario de su cargo y envía actividades. | Ve la ficha y el porcentaje calculado; aprueba o rechaza su validez. |
| Horarios | Consulta el cronograma de actividades de su cargo. | Edita y publica los cronogramas. |
| Bienestar | Responde cuestionarios habilitados y consulta su historial. | Gestiona campañas y consultas permitidas. |
| Ranking y premios | Consulta resultados y premios disponibles. | Consulta evaluaciones aprobadas y administra premios. |
| Avisos | Recibe recordatorios de jornadas KPI pendientes. | Consulta avisos administrativos. |

El **cronograma de actividades de SIGD** y las **marcaciones del sistema de Asistencias** son cosas distintas.

## Arquitectura

```text
App Android SIGD
       │ HTTPS + sesión
       ▼
API PHP de SIGD ─────► wsnet_websiteplus
       │                Formularios, evaluaciones, horarios,
       │                bienestar, puntos y premios
       ▼
wsnet_bd_asistencia
Cuentas, trabajadores, cargos, estado laboral y jornadas exigibles
```

La app no crea otra cuenta. El backend lee el estado laboral actual de Asistencias. Si el cargo o el estado cambia, la app debe consultar el servidor de nuevo. Las bases tienen funciones distintas y se configuran por separado.

### Flujo de un KPI

1. El trabajador abre el formulario permitido para su cargo y registra sus resultados.
2. La API recibe y conserva la ficha. **Recibido** no significa **aprobado**.
3. El servidor calcula el porcentaje desde cantidades registradas, metas por cargo y turnos exigibles. Los niveles porcentuales son comunes a todos los cargos.
4. El administrador revisa la ficha y aprueba o rechaza su validez; no inventa un porcentaje manual.
5. Solo una evaluación aprobada acredita puntos. En el cierre mensual, cada día KPI exigible participa en el promedio: si no hubo entrega aprobada cuenta 0 %; permisos y vacaciones aprobados se excluyen. El ranking provisional de Inicio y Ranking aplica la misma regla hasta los plazos ya vencidos, sin adelantar el día actual ni una semana abierta. Por eso un KPI diario con metas de cuatro tareas puede subir de 25 en 25, pero el promedio mensual admite valores intermedios. Los premios por puesto usan el cierre definitivo y los empates comparten posición.

El menú **Metas del cálculo oficial** permite cambiar las cantidades que usa el servidor para las fichas nuevas. Los textos de la lámina siguen siendo editables por separado; el administrador debe mantener ambos valores coherentes. Cada ficha recibida conserva la revisión numérica con la que será evaluada. Véase la [guía de publicación de esta corrección](docs/PUBLICAR_CORRECCIONES_METAS_Y_ALTAS_2026-11-22.md).

## Carpetas principales

| Ruta | Contenido |
| --- | --- |
| [`app/`](app/) | App Android en Java y XML. |
| [`backend/public/index.php`](backend/public/index.php) | Entrada y rutas de la API PHP. |
| [`backend/src/`](backend/src/) | Autenticación, permisos y lógica del sistema. |
| [`backend/config/config.example.php`](backend/config/config.example.php) | Configuración de ejemplo sin secretos. |
| [`database/migrations/`](database/migrations/) | Cambios versionados de la base SIGD. |
| [`database/seeds/`](database/seeds/) | Plantillas y metas para publicación controlada. |
| [`integration/asistencia/`](integration/asistencia/) | Cambios de integración para la web de Asistencias. |
| [`docs/`](docs/) | Contratos, guías y auditorías. |

## Abrir y compilar

Requisitos: Android Studio, JDK 11 o compatible con el proyecto, Android SDK 37 y conexión para obtener dependencias Gradle la primera vez.

1. Clona el repositorio y abre **la carpeta raíz** en Android Studio, donde está `settings.gradle.kts`. No abras solo `app/`.
2. Espera Gradle Sync. Android Studio creará `local.properties` con la ruta del SDK de tu equipo.
3. Compila y ejecuta las pruebas unitarias en PowerShell:

   ```powershell
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
   ```

4. Ejecuta la configuración `app` en un emulador o teléfono. El APK de `app/build/outputs/apk/debug/` sirve para desarrollo, no es una entrega firmada.

La URL de la API está en [`ApiClient.java`](app/src/main/java/pe/net/ws/kpiweb/core/network/ApiClient.java). Si pruebas contra un servidor local, cambia esa dirección para tu entorno. No uses datos reales de producción en las pruebas.

## API y pruebas

Para un entorno PHP local, copia [`config.example.php`](backend/config/config.example.php) a `backend/config/config.php` y completa las conexiones y secretos locales. `config.php` está excluido de Git. La base SIGD y la base de Asistencias deben apuntar a sus esquemas respectivos.

La suite de integración usa una instancia MariaDB **sintética y aislada**. Ejemplo en Windows con XAMPP instalado en `C:\xampp`:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File backend/tests/run_employees.ps1 `
  -PhpExe C:/xampp/php/php.exe -MariaDbBin C:/xampp/mysql/bin
```

Las pruebas locales usan datos sintéticos y no sustituyen la comprobación en teléfonos y cuentas de producción. Consulta [requisitos y cobertura](docs/EMPLEADOS_PRUEBAS.md) y la [auditoría actual](docs/AUDITORIA_ACTUAL_2026-12-02.md).

## Publicación y seguridad

GitHub almacena el **código fuente**. Publicar una versión funcional también requiere migraciones pendientes, PHP actualizados en cPanel, configuración privada del servidor y un APK de esa misma versión. Haz primero un respaldo actual y comprueba al final acceso, envío, revisión y ranking con cuentas autorizadas.

- [Revisión funcional y pendientes](docs/REVISION_PRE_GITHUB_2026-11-22.md)
- [Auditoría actual de publicación](docs/AUDITORIA_ACTUAL_2026-12-02.md)
- [Sesión persistente y APK release firmado](docs/PUBLICAR_SESION_Y_RELEASE_2026-12-02.md)
- [Guía de publicación en cPanel](docs/GUIA_PUBLICACION_INTEGRAL_KPI_2026-11-14.md)
- [Integración con Asistencias](docs/INTEGRACION_ASISTENCIAS_CICLO_LABORAL_2026-11-22.md)
- [Limpieza controlada de pruebas](docs/PLAN_LIMPIEZA_FINAL_2026-11-22.md)
- [Índice completo de documentación](docs/INDICE.md)

No subas `backend/config/config.php`, respaldos SQL reales, fotos de trabajadores, `storage/`, APK generados, claves privadas ni archivos de configuración local de Android Studio.

## Límites conocidos

- El cuestionario Ryff requiere una versión validada antes de usarlo como evaluación psicológica. El motor conversacional local no equivale a una IA generativa abierta.
- El cierre mensual se intenta automáticamente desde el cron para los meses terminados; se pospone si quedan reportes sin revisar, evaluaciones pendientes o conflictos de premios.
- Los avisos remotos requieren que cada teléfono registre su token Firebase y permita las notificaciones. La aceptación por Firebase no demuestra por sí sola sonido o vibración.
- Hay un APK release firmado con la clave privada de SIGD. Los teléfonos con APK debug requieren la [transición de firma](docs/PUBLICAR_SESION_Y_RELEASE_2026-12-02.md) para instalarlo; Android no permite sustituirlo directamente sin desinstalar.

Consulta la [auditoría actual](docs/AUDITORIA_ACTUAL_2026-12-02.md) para el estado comprobado y lo que falta verificar.
