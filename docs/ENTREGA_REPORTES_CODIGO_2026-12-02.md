# Reportes KPI y código del trabajador — 2 de diciembre de 2026

La cuenta, las tarjetas de Personal y la bandeja de Reportes muestran `codigo_trabajador` tal como está registrado en Asistencias. `id_trabajador` sigue siendo una clave interna de la API y ya no se presenta como código laboral. Si Asistencias no tiene código para una persona, la cuenta muestra «No disponible»; la aplicación no inventa un `WS-` a partir del ID.

Reportes KPI del administrador tiene un resumen de fichas recibidas, por decidir y aprobadas; filtros por estado; búsqueda por nombre, cargo, código y fecha; y tarjetas con foto, nombre, cargo, código, jornada, estado y porcentaje identificado como preliminar o confirmado. La ficha mantiene la revisión y decisión actuales.

## Publicación

1. Respaldar la vista `trabajadores` de `wsnet_websiteplus` y los tres controladores PHP vigentes.
2. Ejecutar `database/patches/20261202_codigo_trabajador_vista.sql` en `wsnet_websiteplus`. Esa vista continúa leyendo `wsnet_bd_asistencia` y solo agrega la columna que ya existe allí. No modifica registros laborales ni KPI.
3. Reemplazar `AuthController.php`, `PersonalController.php` y `KpiOfficialAdminController.php` en `/opt/wsnet/websiteplus_backend/src/Controllers/`.
4. Instalar la versión 23 del APK. Cerrar y abrir la app para renovar los datos de la cuenta. La versión release solo actualiza otras instalaciones firmadas con la misma firma release; un teléfono que tenga la compilación debug necesita la compilación debug para conservar sus datos.

No publicar los PHP antes de actualizar la vista: el acceso usa `codigo_trabajador` y fallaría si la columna aún no existe en la vista.

## Verificación

- Acceder con un usuario que ya tenga código `WS-` en Asistencias. Comprobar el mismo código en Mi cuenta y Personal.
- Acceder como administrador y revisar Reportes KPI con fichas recibidas: filtrar por estado, buscar por nombre y código, abrir una ficha y volver a la bandeja.
- Verificar en pantalla pequeña y en ambos temas que los nombres largos, la foto y el estado sean legibles.

Pruebas locales: compilaciones debug/release y pruebas Android aprobadas; 895 comprobaciones backend en bases sintéticas aisladas. La publicación y comprobación en producción dependen de los pasos anteriores.
