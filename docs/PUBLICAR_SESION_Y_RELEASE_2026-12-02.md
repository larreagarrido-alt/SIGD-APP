# Sesión persistente y APK firmado — 2 de diciembre de 2026

## Qué cambió

- El token de acceso Android conserva su vida corta. El token de renovación cifrado en Android Keystore dura hasta 365 días sin uso y se rota al usar SIGD. El cierre de la app o la eliminación de la tarjeta de recientes no borran la sesión.
- El inicio facial deja de limitar la renovación a una hora. Sigue validando el vínculo facial, el dispositivo autorizado, el estado laboral y la contraseña en el servidor.
- Cerrar sesión, revocar el dispositivo, cambiar la contraseña o inactivar/desvincular al trabajador invalida el acceso. El sistema no promete mantener una sesión revocada o un teléfono sin datos de aplicación.
- El token cifrado de renovación se excluye de las copias y transferencias automáticas de Android.
- El APK release se firma con la clave privada de SIGD y no tiene la bandera de depuración. La clave y `keystore.properties` se guardan solo en `Documentos/SIGD_claves_privadas`; no se suben al repositorio ni a cPanel.

## Publicación

1. Respaldar el PHP actual y reemplazar únicamente `websiteplus_backend/src/Auth/TokenService.php` con el archivo de este proyecto o del paquete de entrega. No hay migración SQL.
2. Distribuir `SIGD-20261202-release-v15.apk` en teléfonos **sin una instalación debug previa**. Iniciar sesión una vez y permitir notificaciones. Mantener el cron KPI cada 15 minutos y la clave privada Firebase en el servidor.
3. En teléfonos que ya usan el APK debug, `SIGD-20261202-debug-v15.apk` se puede instalar encima sin borrar datos. **Android no permite instalar el release firmado con otra clave encima del debug.** Para migrar esos teléfonos al release, enviar antes todos los borradores KPI que deban conservarse, respaldar cualquier historial local necesario, desinstalar el debug, instalar el release y volver a iniciar sesión y registrar seguridad facial. Los datos ya enviados a la API permanecen en el servidor.
4. Con cada cuenta instalada, abrir Avisos y comprobar registro Firebase. Probar una notificación real con SIGD cerrada en al menos un teléfono de colaborador y otro del administrador. El servicio puede entregar con la app fuera de recientes; Android puede impedirlo si se desactivaron notificaciones, hay ahorro extremo de batería o se pulsó **Forzar detención**.
5. Si una sesión facial emitida por el PHP anterior ya superó su hora de renovación, esa cuenta necesitará iniciar sesión una vez después del cambio. Las sesiones nuevas reciben la duración ampliada; las vigentes se amplían al renovarse.

## Comprobación local

- 884 casos de integración con bases sintéticas aisladas pasaron, incluidas renovaciones y revocaciones.
- `assembleRelease`, `assembleDebug` y pruebas unitarias Android pasaron.
- Se instaló el release en un emulador limpio y abrió la pantalla de acceso sin cierre inesperado. La primera compilación optimizada falló al iniciar Firebase; se desactivó esa optimización y se repitió la prueba con el APK corregido. No se introdujeron credenciales reales en el emulador.
- La firma release usa el certificado SIGD SHA-256 `c1b49c2648f5c76a0f9865239afe6c2662d49ecb634d3ef6f11ac4df8999dc08`.

Conservar una copia privada de **ambos** archivos de `Documentos/SIGD_claves_privadas`. Si se pierde la clave de firma, futuras versiones no podrán actualizar el APK release instalado.
