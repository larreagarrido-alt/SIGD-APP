# Revisión de entrega SIGD — 2 de diciembre de 2026

## Resultado del proyecto local

- Android compila con Firebase y pasa 287 pruebas unitarias; versión preparada: `10 / 1.0-20261202.3`.
- Los 68 PHP de `backend/src`, `backend/bin` y `backend/public` pasan sintaxis.
- La integración con bases aisladas pasa 885 casos: autenticación, altas e inactivación desde Asistencias, horarios y permisos, formularios KPI, cálculo automático, aprobación, ranking, premios y Bienestar. No se usó la base real.
- La API pública responde 200 en `health` y 401 en siete rutas protegidas sin sesión. Eso comprueba el enrutador, no la versión exacta de los PHP publicados ni los datos de cada cuenta.
- No hay un dispositivo ADB conectado para verificar sonido, vibración, cierre de la app ni navegación real.

## Ajustes de esta revisión

- Un KPI de un turno exigible y no entregado pasa de «por vencer» a «vencido» a las 20:00 de Lima del mismo día. Al enviar la ficha o aprobarse un permiso, se elimina el aviso pendiente.
- La tarea del servidor agrega los turnos pendientes del equipo y crea avisos para el administrador. Al dejar de existir pendientes, retira el aviso correspondiente. Se excluye personal inactivo y situación laboral no vigente.
- El reintento de envío remoto se limita a avisos de los últimos siete días para evitar una ráfaga de notificaciones antiguas al registrar teléfonos nuevos.
- Al abrir Avisos del administrador se calculan los pendientes del personal activo antes de generar el resumen, incluso si ningún trabajador abrió la app. Así se guardan en la BD y aparecen en su bandeja; la alerta con SIGD cerrada depende del proceso periódico del servidor y de tokens Firebase.
- El sondeo con SIGD visible reconoce los avisos del equipo y abre la bandeja del administrador; los avisos personales abren la del colaborador.
- Firebase envía avisos como datos de alta prioridad. Android verifica la cuenta activa y las preferencias antes de mostrarlos, también si recibe el mensaje en segundo plano.
- La bandeja ahora muestra «KPI sin verificar» si el servidor no logra comprobar los recordatorios; así no informa falsamente «Sin pendientes».
- La bandeja indica «Avisos del teléfono sin activar» cuando el servidor no tiene un token Firebase para ese dispositivo. La prueba integral comprobó los estados antes y después de registrar un token.
- «Formularios KPI recibidos» abre ahora las fichas enviadas. Los avisos del equipo por KPI pendiente o vencido abren la lista de entregas exigibles de la semana correspondiente, con el trabajador y cargo.
- El premio por posición del ranking se asigna en el cierre mensual. Se retiró el canje de puntos de los flujos nuevos; no se borró el historial antiguo.
- El cambio de contraseña de una cuenta real ya no abre una simulación local; indica que debe gestionarse en Asistencias.
- Se actualizaron dos datos sintéticos de la prueba integral que aún suponían una escala antigua de puntos y permitían canje a Gerencia.

## Condiciones para instalar a todo el equipo

1. Publicar juntos los cinco PHP del paquete `SIGD_VERIFICACION_20261202` y conservar copia de los actuales. No hay migración SQL nueva para estos ajustes.
2. Confirmar que el alojamiento ejecuta `websiteplus_backend/bin/dispatch_kpi_push.php` con PHP CLI cada 15 minutos. Subir el archivo no programa la tarea. Si el panel no ofrece trabajos cron, solicitarlo al proveedor. La salida debe informar avisos preparados y aceptados por FCM.
3. En un teléfono de colaborador con turno exigible y otro de administrador, instalar el mismo APK y entrar con sus cuentas. Confirmar permisos de notificación y canal no silenciado. Comprobar aviso de «por vencer» después de las 12:00 o 17:00, aviso «vencido» después de las 20:00, recepción por el administrador y desaparición al entregar la ficha. Repetir con SIGD cerrada. No crear entregas ficticias en producción para esta prueba.
4. La consulta de producción del 2 de diciembre mostró V033 aplicada y **0 dispositivos con push, 0 avisos KPI personales y 0 avisos KPI de equipo** antes de publicar esta corrección. Después de subirla, abrir Avisos con la cuenta Administrador y repetir `AUDITORIA_SOLO_LECTURA.sql`: las filas de aviso deben aumentar si existen turnos exigibles sin ficha. Después de instalar este APK y entrar con ambas cuentas, el número de dispositivos debe ser al menos 2 y cada bandeja debe dejar de mostrar «Avisos del teléfono sin activar». Verificar que el alojamiento puede leer `websiteplus_backend/config/firebase-service-account.json`. No compartir ni publicar esa clave.
5. Verificar una cuenta nueva, otra inactiva, un día de permiso/vacaciones y un cambio de cargo contra el servidor real. El laboratorio comprobó la lógica; no demuestra que el esquema y los PHP de producción estén actualizados.
6. Auditar y limpiar los datos de prueba identificados previamente solo después de un respaldo actual y de confirmar los registros exactos. Esta revisión no borró reportes, evaluaciones ni premios reales o de prueba.

## Límite de publicación

El APK actual es **debug**, firmado con la clave de desarrollo. Sirve para la prueba controlada y para actualizar los teléfonos que ya usan la misma firma; no se considera una compilación de producción para distribuir a todos. El proyecto no contiene una configuración de firma release. Una firma release diferente no actualizaría sin más los APK debug instalados; hay que definir esa transición sin perder datos antes de la distribución general. El Motorola conectado sí permitió instalar y comprobar la versión 10 de prueba.

Tampoco puede garantizarse una vibración si Android bloquea notificaciones, silencia el canal o detiene la aplicación a la fuerza. Sin ejecución periódica del servidor no hay aviso remoto a la hora de vencimiento cuando nadie abre SIGD.

Las fotos personales no se importan mediante `AUDITORIA_SOLO_LECTURA.sql`: esa consulta solo lee conteos. La API sirve los archivos de `websiteplus_backend/storage/profile-photos` y los relaciona con el ID de trabajador de Asistencias.
# Estado comprobado en producción, 2 de diciembre

La auditoría posterior a la subida mostró 14 cuentas laborales activas, 14 con formulario aprobado y 14 candidatas a avisos. Aun así, `wp_notificaciones` tenía 0 avisos `kpi_turno` y 0 `kpi_equipo`. Había 1 dispositivo registrado sin token FCM. En Administrador y Colaborador, Avisos mostraba «KPI sin verificar». Por tanto, **no está comprobado que los recordatorios funcionen en producción**; no borrar datos de prueba ni distribuir masivamente el APK todavía.

Se amplió la aceptación de tokens FCM opacos en `PushController.php` y se añadió a Avisos del administrador un código de soporte al tocar «KPI sin verificar». Después de subir `PushController.php` y `NotificationsController.php` y ejecutar el APK recompilado, ese código permitirá localizar el fallo de sincronización. Se dejó una consulta agregada de solo lectura en `docs/DIAGNOSTICO_AVISOS_PRODUCCION_2026-12-02.sql`.

El código en producción fue `PDOException@NotificationsController.php:245`, en la preparación del `DELETE` de un aviso de equipo. El controlador cambió a `UPDATE` para marcar avisos ya resueltos, sin requerir permiso de borrado y sin dejar alertas pendientes falsas. Falta verificar con la nueva auditoría que aparezcan avisos personales y de equipo, que el teléfono tenga token FCM y que un aviso llegue con la app cerrada.

Después de subir ese cambio, en el teléfono del Administrador aparecieron seis avisos KPI reales de la API y seis notificaciones Android; «Ver entregas pendientes» abrió la lista de personas. Como esos avisos eran de días de prueba, inicialmente se fijó el sábado 5 de diciembre como inicio oficial. Más tarde, el usuario confirmó **el 2 de diciembre de 2026** como fecha oficial: `KpiOfficialScore::LAUNCH_DATE` quedó en esa fecha. El script de cron toma la fecha de esa constante.

## Revisión posterior del 2 de diciembre

- El trabajo cron quedó visible en el cPanel clásico con `*/15 * * * *` y el comando `/usr/local/bin/php /opt/wsnet/websiteplus_backend/bin/dispatch_kpi_push.php`. La ejecución y la aceptación FCM todavía requieren la primera salida del cron.
- Se corrigió el aviso de recepción para mostrar el nombre del trabajador y la hora de recepción del servidor en Lima. Los KPI oficiales sin formulario vinculado ya no pueden aprobarse por la ruta heredada de valor manual; la calificación oficial se limita a 100 %.
- El ranking vivo filtra también a los trabajadores inactivos. El mes nuevo consulta únicamente sus evaluaciones aprobadas, sin arrastrar puntos del mes anterior. Gerencia sigue excluida del concurso.
- Android registra el token Firebase al iniciar sesión y vuelve a intentarlo al regresar a la app, corrigiendo la falta de registro tras una primera instalación.
- Paquete consolidado: `C:\Users\Jair L.G\Downloads\SIGD_REVISION_KPI_20261202`. Contiene nueve PHP en rutas equivalentes de cPanel y el APK de desarrollo actualizado. Los cálculos y premios pasaron sus pruebas aisladas; falta verificar una entrega, una aprobación, un token y una ejecución del cron en producción antes de distribuir a todos.
- La periodicidad se confirmó: Programación y Diseño Junior se aprueban por día; los demás cargos, al terminar la semana. El cierre mensual se invoca también desde el cron y excluye meses anteriores al 2 de diciembre.
- El APK consolidado es la versión 11. La auditoría de producción posterior encontró 4 formularios KPI, 4 evaluaciones, 1 aprobación, 1 movimiento de 20 puntos y 4 evaluaciones de Bienestar con 36 respuestas. El usuario confirmó que esos registros y los cuatro premios inactivos son pruebas, y que ya exportó un respaldo actual. Identificó los formularios 11–14, evaluaciones KPI 1–4, movimiento 1, evaluaciones de Bienestar 7–10 y premios 1–4. La limpieza condicionada está en `C:\Users\Jair L.G\Downloads\SIGD_REVISION_KPI_20261202\LIMPIEZA_PRUEBAS_VERIFICADA.sql`; conserva los avisos oficiales desde el 2 de diciembre. La publicación y verificación en cPanel siguen pendientes.
- El usuario ejecutó la limpieza en producción. Sus capturas mostraron `LISTA: borrar pruebas identificadas` y luego `LIMPIEZA EJECUTADA`, con cero formularios KPI, evaluaciones KPI, movimientos de puntos, evaluaciones y respuestas de Bienestar, premios y avisos. No se modificaron las definiciones oficiales ni los usuarios. Los nueve PHP y el APK consolidados aún requieren publicación y comprobación de token Firebase, cron y un aviso real.
- El usuario confirmó la subida de los nueve PHP y la apertura del APK versión 11. En la primera consulta de producción había un token pero cero avisos. Tras abrir Avisos del administrador, la segunda consulta mostró **1 dispositivo con token, 7 avisos KPI personales, 1 aviso del equipo y 1 aviso aceptado por FCM**; los formularios, movimientos y premios de prueba permanecen en cero. Esto demuestra persistencia y al menos una aceptación remota por Firebase. Todavía no demuestra que cron haya corrido sin abrir la app ni que los otros teléfonos reciban sonido o vibración.
- Los correos del cron de 12:15 y 12:30 mostraron `Avisos preparados: 0; aceptados por FCM: 0`. El de 12:45, tras publicarse los cambios y cerrar SIGD, mostró `Avisos preparados: 7; aceptados por FCM: 0`. Confirma que el proceso periódico lee los avisos sin abrir la app. El 0 de FCM en esa pasada se explica porque solo había un dispositivo con token y el aviso del administrador ya figuraba aceptado; los siete avisos personales esperan los teléfonos de sus destinatarios. La vibración con SIGD cerrada se comprobará con el próximo aviso real después de instalar a los demás.
- La lista abierta desde avisos del equipo mezclaba Gerencia y ambos turnos, por lo que podía mostrar más personas que el aviso. La versión 12 y `DashboardController.php` del paquete `SIGD_AJUSTE_AVISOS_20261202` filtran fecha, turno y grupo al abrir desde una notificación. La vista semanal completa de Inicio se conserva. Se compiló Android y pasaron sus pruebas; falta comprobación visual en el teléfono.
- El usuario publicó `DashboardController.php`, instaló la versión 12 y envió una captura de la lista abierta desde el aviso de mañana: **7 opciones**, todas del **2 de diciembre, turno de mañana**, sin Gerencia. Coincide con los siete avisos KPI personales registrados. La navegación quedó verificada visualmente en ese teléfono.
