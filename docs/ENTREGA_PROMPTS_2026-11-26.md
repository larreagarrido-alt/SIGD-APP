# SIGD · entrega de revisión del 26/11/2026

## Cambios preparados

- Menús de Administrador y Colaborador compactos, con foto y accesos reales; se retiró la firma visual «jadiel».
- Inicio de sesión recuperado al volver a abrir la app, y fotos con miniaturas en caché privada.
- Premios con destinatarios generales, por cargo, agencia o trabajador; el servidor comprueba a quién puede mostrarlos. Los borradores permanecen privados. Los premios publicados generan avisos internos para los destinatarios.
- Selector visual compartido para Premios, actividades de Bienestar y campañas Ryff. Buscar, seleccionar, confirmar y cancelar conservan la lógica; cancelar descarta cambios.
- Bienestar administrativo separa evaluación semanal, mensual y Ryff. Los dos primeros apartados leen sus cuestionarios propios y muestran participación real. El servidor oculta conteos en grupos de menos de cinco personas y no envía respuestas privadas.
- Las actividades publicadas avisan a sus destinatarios; un cambio de fecha genera otro aviso y guardar sin cambios no lo duplica.
- Los formularios KPI guardados generan acuse para el trabajador y aviso para los revisores. El administrador conserva KPI personales sin participar en puntos competitivos.
- La ficha de Programación recibida muestra el porcentaje oficial calculado por el servidor y el desglose de tareas que suman a la meta del día. El porcentaje y los puntos locales del formulario ya no se presentan como resultado oficial al administrador.

## Publicación en cPanel

Primero conserva copia de los PHP que ya hay en el servidor. Del paquete `SIGD_ENTREGA_TRES_PROMPTS_20261126/CPANEL`, reemplaza:

| Archivo del paquete | Ruta del servidor |
| --- | --- |
| `public_html/websiteplus-api/index.php` | `public_html/websiteplus-api/index.php` |
| `websiteplus_backend/src/Controllers/KpiController.php` | misma ruta |
| `websiteplus_backend/src/Controllers/KpiFormsController.php` | misma ruta |
| `websiteplus_backend/src/Controllers/NotificationsController.php` | misma ruta |
| `websiteplus_backend/src/Controllers/PremiosPublicacionesController.php` | misma ruta |
| `websiteplus_backend/src/Controllers/WellnessAdminController.php` | misma ruta |

La migración `SQL/V032__premios_destinatarios.up.sql` corresponde a Premios. La consulta `SQL/VERIFICAR_V032.sql` devolvió **1** en producción; **no vuelvas a importar V032**. El usuario confirmó que subió los seis PHP de esta tabla. No se necesita Cron Jobs para abrir los premios programados: el backend prepara su aviso cuando el destinatario consulta la bandeja después de la fecha de inicio. El archivo `bin` es opcional si el alojamiento llega a ofrecer cron.

Instala el `SIGD-debug.apk` del paquete después de publicar los PHP. La instalación con `adb install -r` conserva los datos locales; no desinstales la aplicación.

## Comprobaciones hechas

- Android compiló y completó sus pruebas unitarias.
- El laboratorio local aislado completó **864** verificaciones de backend, incluidas la separación semanal/mensual, privacidad de grupos pequeños y avisos de actividades sin duplicados.
- Se inspeccionó la portada administrativa, el nuevo panel semanal y el selector de Premios en Android oscuro.
- Tras detectar una discrepancia visible entre el porcentaje local y el oficial en un reporte de Programación, se corrigió la ficha de lectura. Se recompiló, las pruebas unitarias pasaron y se instaló el APK actualizado conservando datos.
- El HTTP 500 de «Mis avisos» tras la publicación se atribuyó a un `DELETE` de avisos de premios en cada lectura. Se retiró esa operación; los avisos de premios fuera de alcance se filtran en el servidor. El laboratorio aislado pasó 865 verificaciones. Esta corrección requiere reemplazar `NotificationsController.php` y `PremiosPublicacionesController.php` en cPanel.
- Tras confirmar el usuario la subida de esos dos PHP, se abrió «Notificaciones» en el teléfono conectado: «Mis avisos» cargó con una notificación y sin HTTP 500.

## Límites pendientes

- No existe un proyecto Firebase ni otro servicio push configurado. Los avisos internos se sincronizan al abrir la app o durante su consulta activa; con la app cerrada no pueden producir vibración inmediata.
- Se necesitan pruebas de extremo a extremo con cuentas autorizadas del administrador y colaborador después de la subida. No se enviaron publicaciones ni notificaciones de prueba a producción.
- Falta modelar cancelación de actividades con aviso específico, recordatorios de vencimiento y prioridad persistente. También faltan tendencias comparables basadas en una población histórica estable, distribución agregada de respuestas validada y una revisión visual completa en modo claro. Estas funciones no deben anunciarse como terminadas.
