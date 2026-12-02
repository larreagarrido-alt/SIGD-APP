# Auditoría actual de SIGD — 2 de diciembre de 2026

Esta revisión distingue pruebas del código, evidencia del servidor y comprobaciones aún necesarias en los teléfonos. No declara terminada una función solo porque exista una pantalla o porque una petición a Firebase haya sido aceptada.

## Comprobado

| Área | Evidencia |
| --- | --- |
| Inicio oficial | `KpiOfficialScore::LAUNCH_DATE` es `2026-12-02`; los turnos anteriores no se vuelven exigibles. |
| Datos de prueba | Tras respaldo y limpieza confirmada por el equipo, la consulta de producción devolvió cero fichas KPI, evaluaciones, movimientos de puntos, evaluaciones y respuestas de Bienestar, premios y avisos anteriores. No se borraron usuarios ni definiciones oficiales. |
| Avisos KPI | Una consulta posterior mostró siete avisos personales y uno de equipo del período nuevo. Un aviso fue aceptado por FCM. |
| Cron | El panel mostró la tarea `*/15 * * * *` para `dispatch_kpi_push.php`. El correo de ejecución informó `Avisos preparados: 7; aceptados por FCM: 0` sin abrir la app. Un resultado 0 en esa pasada no es un aviso enviado a los siete trabajadores. |
| Destinatarios del aviso | La lista del turno de mañana mostró siete trabajadores del 2 de diciembre, todos con turno de mañana; Gerencia quedó fuera. |
| Cálculo | `KpiOfficialScore` calcula por cargo y limita cada componente al 100 %, conservando las cantidades originales; en los cargos semanales los días exigibles no enviados cuentan como 0 %. La aprobación usa el cálculo del servidor. Las pruebas unitarias y de integración locales pasaron, pero todavía no se ha observado una ficha nueva aprobada en producción después de la limpieza. |
| Ranking | La consulta del mes actual suma solo evaluaciones aprobadas del mes y excluye Gerencia y trabajadores inactivos. El mes nuevo no arrastra puntos del anterior. |
| Asistencias y personal | La pantalla de asistencias con sesión real consulta la API; Personal usa `LivePersonalDataSource`. Las clases de demostración encontradas no son la fuente activa de estas pantallas con una sesión real. |

## Falta comprobar antes de decir «listo para todos»

1. **Versión del teléfono:** el cambio Android v14 abre el detalle informativo de un aviso KPI sobre Notificaciones, sin llevar al Dashboard. Compiló y pasó pruebas locales, pero aún falta una captura o verificación visual del APK v14 instalado en el teléfono. El APK está en `Descargas/SIGD_AJUSTE_AVISOS_20261202/APK/SIGD-20261202-v14.apk`.
2. **Push en otros teléfonos:** en la última consulta solo había **un dispositivo con token Firebase**. Cada trabajador debe iniciar sesión y conceder permisos en su teléfono. Se debe observar un aviso real con SIGD cerrada, su hora, sonido o vibración según ajustes Android y la desaparición del pendiente al enviar. El cron y un FCM aceptado no prueban esas experiencias por sí solos.
3. **Ciclo KPI de producción:** tras la limpieza no había fichas ni puntos. Falta verificar con una entrega real: ficha y porcentaje en Reportes, aviso de recepción al administrador con nombre y hora, aprobación o rechazo, puntos solo tras aprobación y posición correcta en ranking. No se debe inflar una ficha para probar el sistema: el servidor calcula el porcentaje, pero la validez de cantidades declaradas requiere revisión humana.
4. **Premios reales:** el catálogo quedó vacío tras retirar cuatro premios de prueba. La asignación por puesto del ranking no puede entregar premios reales hasta que el administrador publique las reglas y premios reales. El cierre automático de diciembre solo podrá observarse al terminar el mes y resolver todas las revisiones y conflictos.
5. **Distribución:** el APK actual es una compilación de desarrollo. Para una entrega formal falta firma release y un plan de actualización para quienes ya instalaron el APK debug. No cambiar la firma a mitad de la instalación general sin ese plan.

## Riesgos del código que no son fallos observados en producción

- Quedan clases y textos de demostración en el árbol Android. La asistencia y Personal autenticados usan la API, y la pantalla oficial de Bienestar intercepta la vista antigua. Conviene retirar ese código muerto en una versión posterior, con regresión visual, para reducir tamaño y confusión de mantenimiento.
- El asistente de Bienestar usa un motor local con historial por cuenta; sus respuestas no tienen la capacidad de aprendizaje general de una IA generativa. No debe presentarse como diagnóstico ni como modelo que aprende de todos los usuarios.
- El envío FCM solo registra que el servicio aceptó el mensaje, no que Android lo mostró o que una persona lo leyó. El estado de lectura de Avisos es independiente.

## Fuente de esta auditoría

Código actual de Android y PHP, pruebas locales previas, capturas de phpMyAdmin y cPanel aportadas por el equipo el 2 de diciembre, y correos del cron de ese día. La revisión no accedió directamente a las sesiones privadas de los demás teléfonos ni ejecutó una aprobación real después de la limpieza.
