# Revisión de los tres prompts de SIGD — 26/11/2026

Esta lista distingue funciones comprobadas, cambios preparados y funciones que aún requieren implementación. No se usaron respuestas privadas de Bienestar ni se modificaron datos de producción.

**Actualización de publicación:** `VERIFICAR_V032.sql` devolvió 1, por lo que V032 ya estaba aplicada y no se importó de nuevo. El usuario confirmó la subida de los seis PHP de `SIGD_ENTREGA_TRES_PROMPTS_20261126`. La consulta de participación semanal y mensual respondió en producción. El APK del paquete se recompiló y se instaló conservando datos después de corregir el porcentaje que mostraba la ficha de Programación recibida. Los apartados «Pendiente» y «Publicación» de abajo describen el estado en que se redactó la auditoría inicial; para el estado actual usa `ENTREGA_PROMPTS_2026-11-26.md`.

## Comprobado en esta revisión

- **Sesión:** el APK conserva la cuenta al cerrar el proceso desde Android y volver a abrir. La entrada verifica la sesión con el servidor antes de mostrar el panel. Se instaló sin borrar datos y se comprobó la apertura del panel administrativo tras `force-stop`.
- **Fotos:** los avatares autenticados ahora usan miniaturas y caché privada durante diez minutos. La caché se limpia al cerrar sesión; una rotación del token no deja la foto en blanco.
- **Menús:** encabezado SIGD compacto, foto y primer nombre reales, accesos de ambos roles, centro de gestión y barra inferior. Las opciones de Sistema y cuenta se agrupan en una tarjeta con separadores. Se retiró la tarjeta institucional grande y la firma de desarrollo «jadiel» de las vistas y cadenas afectadas. El pie muestra el logo Website y «Agencia Creativa · 2026».
- **KPI y avisos:** un formulario nuevo guardado crea un acuse para el trabajador y un aviso para revisión; aprobar u observar una evaluación avisa al trabajador. El administrador no recibe puntos competitivos. Se corrigió la consulta periódica del administrador cuando el token se renueva.
- **Notificaciones en pantalla:** los accesos informativos inferiores y los filtros de recordatorios y avisos de equipo ya navegan o filtran. Los avisos de formularios se clasifican como KPI.
- **Asistentes:** las preguntas sugeridas cambian según la consulta en ambos roles. El colaborador conserva reglas locales transparentes y la consulta de actividades autorizadas; el administrador conserva su respuesta del servidor. Ninguno lee respuestas psicológicas individuales para generar el chat.
- **Premios (paquete V032 aún sin publicar):** el administrador puede elegir general, cargos, agencias o trabajadores. El selector permite buscar por nombre o cargo y muestra foto o inicial de cada trabajador. La API valida IDs reales de Asistencias y protege catálogo, detalle e imagen. La publicación inmediata crea avisos solo para destinatarios; al cambiar el alcance se retiran avisos que ya no corresponden. Un proceso CLI idempotente prepara los avisos de premios programados cuando entren en vigencia.
- **Selectores:** Premios, destinatarios de actividades, categorías, responsables y campañas Ryff usan un panel compartido con tarjetas, buscador cuando corresponde, fotos, contador y confirmación explícita. Cancelar no cambia los destinatarios. Los desplegables KPI y los calendarios modificados usan colores de tema claro y oscuro.
- **Bienestar periódico:** la portada separa semanal, mensual y Ryff. Un endpoint nuevo cuenta participación real del cuestionario semanal o mensual, con filtros por agencia y cargo; oculta cantidades de grupos menores de cinco y nunca entrega respuestas individuales. La pantalla de campañas y actividades conserva la planificación anterior.
- **Actividades:** publicar una actividad para trabajadores concretos crea un aviso interno únicamente para ellos. Cambiar fecha u hora crea un aviso distinto; guardar sin cambios no lo duplica. Retirar la publicación quita esos avisos. El aviso abre Bienestar.
- **Pruebas:** compilación y pruebas unitarias Android correctas; 864 pruebas sintéticas del backend correctas; sintaxis PHP de los controladores modificados correcta. Se inspeccionaron en Android el menú y el nuevo acceso semanal. La consulta semanal del APK aún devuelve error en producción porque el PHP nuevo no se ha publicado.

## Pendiente para cumplir todo el prompt funcional

1. **Premios por destinatario:** la implementación V032 todavía requiere publicación en cPanel y prueba con dos cuentas reales.
2. **Premios programados:** el alojamiento no ofrece Cron Jobs. El backend prepara el aviso al consultar las notificaciones después del inicio de vigencia, con bloqueo por trabajador para evitar duplicados. No es entrega instantánea con la app cerrada; el proceso CLI queda opcional si en el futuro se habilita cron.
3. **Bienestar administrativo:** falta una base histórica de población elegible para tendencias comparables, distribución de respuestas por categoría y contraste de períodos. La separación y los conteos actuales están hechos; no se inventaron métricas psicológicas.
4. **Actividades y eventos:** se implementaron alcance y avisos de publicación/cambio de fecha; falta modelar cancelación explícita y aviso de evento próximo. Se requieren pruebas reales con dos cuentas después de publicar.
5. **Notificaciones con la app cerrada:** el proyecto no tiene Firebase ni otro canal push. Los registros en base de datos y la consulta mientras la app está abierta no pueden despertar al teléfono de inmediato. Hace falta configurar un proyecto de mensajería, credenciales de servidor y registro de dispositivos antes de prometer sonido o vibración en segundo plano.
6. **Notificaciones:** faltan prioridad persistente, algunos recordatorios automáticos y pruebas físicas entre dos dispositivos sobre cada tipo de aviso. La entrega interna de premios y actividades queda preparada.
7. **Diseño final:** el menú del administrador, el selector de Premios y la portada de Bienestar se revisaron en un teléfono oscuro. Falta revisar el menú de colaborador y los paneles en modo claro, además de adaptar algunos diálogos antiguos de confirmación.
8. **Entrega:** los siete PHP de la primera revisión fueron publicados por el usuario. El nuevo paquete V032 de Premios aún requiere SQL, `PremiosPublicacionesController.php`, `NotificationsController.php` y APK. Verificar después con dos cuentas reales.

## Publicación del cambio comprobado

Desde `C:\Users\Jair L.G\Downloads\SIGD_REVISION_20261126\CPANEL` reemplazar los archivos homónimos en cPanel, conservando antes una copia de los actuales:

| Carpeta del servidor | Archivos |
| --- | --- |
| `websiteplus_backend/src/Controllers/` | `AuthController.php`, `DashboardController.php`, `KpiController.php`, `KpiFormsController.php`, `KpiOfficialAdminController.php`, `PersonalController.php` |
| `websiteplus_backend/src/Kpi/` | `KpiOfficialScore.php` |

El APK de esta revisión es `C:\Users\Jair L.G\Downloads\SIGD_REVISION_20261126\SIGD-debug.apk`. No importar SQL para estos cambios. Esta publicación no completa los puntos pendientes de arriba.
