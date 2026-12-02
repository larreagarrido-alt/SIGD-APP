# Entrega KPI con contraseña — versión 24

Todos los formularios KPI que utilizan `KpiBiometricHelper` permiten elegir huella, rostro o contraseña de la cuenta. La contraseña se comprueba contra el usuario activo de Asistencias mediante `/kpi/confirmar-clave`; se transmite por HTTPS y no se almacena en el teléfono, en preferencias ni en el reporte. Si falla o no hay conexión, la ficha continúa en borrador. Los intentos incorrectos se limitan según la configuración de acceso del servidor.

Se retiraron los caminos de la interfaz que, al fallar el sensor, permitían confirmar el envío con un botón sin comprobar identidad. La sincronización de fichas, la revisión administrativa, los porcentajes y los puntos no cambian.

## Publicación

1. Guardar copia de los archivos vigentes en cPanel.
2. Reemplazar `websiteplus_backend/src/Controllers/KpiFormsController.php` y `public_html/websiteplus-api/index.php` por los del paquete de versión 24.
3. Instalar el APK versión 24. El teléfono con firma debug debe recibir el APK debug; los demás dispositivos que usan firma release deben recibir el APK release.

No hay SQL nuevo. El APK versión 24 necesita el endpoint publicado para verificar la contraseña. Las entregas con huella y rostro siguen disponibles.

## Comprobación

En una cuenta de prueba autorizada: abrir una ficha KPI, elegir «Usar contraseña de mi cuenta» y comprobar que una clave incorrecta no la envía. Luego usar la clave válida y verificar que la ficha llega a Reportes. Comprobar también que Cancelar y una desconexión de red dejan la ficha sin confirmar. No usar fichas reales solo para esta comprobación.

Pruebas automatizadas: 898 verificaciones del servidor en esquemas sintéticos aislados, compilaciones Android debug/release y pruebas unitarias Android aprobadas. Falta la comprobación en el servidor publicado y en un teléfono sin huella.
