# Auditoría de metas KPI — 2 de diciembre de 2026

Se compararon los valores predeterminados de `KpiScoreGoalConfig` (Android), `KpiOfficialGoals` (servidor), las fichas oficiales y `integracionFinalCorreccionDeKPIs.md`. La meta publicada por el Editor Maestro puede cambiar estos valores para formularios nuevos; el servidor conserva la revisión de meta vinculada a cada reporte.

| Cargo | Meta oficial numérica predeterminada | Lectura |
| --- | --- | --- |
| Gerente General | 3, 2, 4, 2, 3, 1 | Lunes a sábado; total 15 |
| Administrador | 4, 4, 4, 4, 4, 2 | Lunes a sábado; total 22 |
| Asistente Administrativo | 23, 11, 11, 9, 14, 4 | Lunes a sábado; total 72 |
| Contador | 45, 17, 24, 12, 8, 12 | Lunes a sábado; total 118 |
| Community Manager | 11, 14, 13, 12, 9, 6 | Lunes a sábado; total 65 |
| Fotógrafo | 3, 3, 3, 3, 3, 2 | Lunes a sábado; total 17 |
| Trafficker Digital | 2, 2, 2, 2, 2, 1 | Lunes a sábado; total 11 |
| Videógrafo | 1, 2, 2, 2, 2, 1 | Lunes a sábado; total 10 |
| Diseñador Gráfico | 25 | Meta semanal; cada día evalúa por separado las piezas exigidas |
| Diseñador Gráfico Senior | 24 | Meta semanal; cada día evalúa por separado las piezas exigidas |
| Asesor de Ventas | 100, 60, 30, 50, 15, 3 | Llamadas, visitas, cotizaciones, seguimientos, prospectos y clientes por semana |
| Programador Junior | 1, 4, 4, 1, 1, 4 | Tareas válidas por día; martes, miércoles y sábado usan el máximo de la banda oficial 2–4 |
| Diseñador Gráfico Junior | 4, 2, 2, 1 | Posts de diseño, videos audiovisuales, posts mixtos y videos mixtos |

## Corrección del Programador Junior

El cálculo exige simultáneamente la cantidad del día y el avance de las categorías trabajadas. Para cada categoría se usa la meta oficial respectiva, con tope de 100 % por categoría. El resultado es el menor de: porcentaje de cantidad diaria, promedio de porcentajes por categoría activa y porcentaje de unidades por categoría sin excedentes. Desarrollo, corrección, mejora, maquetación, integración/API y mantenimiento son las categorías válidas. La tarea entregada cuenta solo si tiene proyecto, descripción de al menos 12 caracteres y horario de inicio y fin coherente. Un pendiente y el número de bugs reportados no aumentan el resultado.

Ejemplo del miércoles: meta diaria 4; una corrección (meta de categoría 4) y una integración (meta de categoría 1) documentadas dan 50 %, no 100 %. Dos integraciones no reemplazan la corrección ni las mejoras: el exceso sobre la meta de la categoría queda limitado. Un formulario vacío da 0 % y 0 puntos. La ficha y el servidor aceptan los horarios de 12 horas (`08:00 am`) que produce el selector y también los de 24 horas; los puntos solo se acreditan tras la aprobación del administrador. La aplicación no puede verificar por sí sola que una descripción sea verdadera: la revisión humana debe contrastar el trabajo y observar una ficha sin respaldo real.

## Contradicciones del documento recibido

Las secciones 9.2 y 10.2 del documento dicen que Videógrafo y Trafficker tienen `≥ 1` cada día y `≥ 6` por semana, pero la tabla final del mismo documento, las fichas oficiales y los valores de Android/servidor indican 10 y 11. La sección 10.2 también pone 4 ajustes semanales para Trafficker, mientras la tabla final y su ficha indican 5. Para esta versión se mantuvieron los valores de las fichas y de la tabla final. La sección 1.3 pide ocultar observaciones de lunes a viernes, pero las secciones por cargo las restauran como opcionales; no se cambió ese comportamiento en esta corrección de cálculo.

## Verificación

`backend/tests/kpi_integration_final_cases.php`: 37 casos correctos para metas, topes, turnos, vacaciones, puntos y periodos. `backend/tests/kpi_official_score_cases.php`: correcto con el ejemplo de miércoles y exclusión de tareas pendientes y categorías inválidas. Las pruebas unitarias Android y los APK debug/release compilaron correctamente. La prueba integral que requiere MySQL local no se pudo ejecutar porque ese servicio no estaba disponible. Esta auditoría confirma el código predeterminado, no las metas que se hayan editado directamente en producción.
