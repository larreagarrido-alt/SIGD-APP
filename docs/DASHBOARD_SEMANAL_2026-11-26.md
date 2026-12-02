# SIGD · Indicadores y evolución semanal

El panel diferencia formularios recibidos de evaluaciones KPI oficiales. Muestra las entregas por día de la semana elegida y permite abrir sus fichas. Las tarjetas de Personal, Formularios, Evaluaciones pendientes y Evaluaciones vencidas abren su destino.

## cPanel

Respalda y reemplaza únicamente `websiteplus_backend/src/Controllers/DashboardController.php` con el archivo de `CPANEL/websiteplus_backend/src/Controllers/` de este paquete. No importes SQL.

## APK

`SIGD-debug.apk` contiene la vista nueva. Instálalo encima de la versión actual, sin desinstalar ni borrar datos.

## Verificación

Compilación y pruebas Android correctas; 867 verificaciones de backend con datos sintéticos. La gráfica cuenta la fecha de recepción del formulario en el servidor. Un formulario recibido no equivale a una evaluación aprobada ni concede puntos.
