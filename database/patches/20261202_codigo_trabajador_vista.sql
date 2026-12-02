-- Ejecutar una sola vez en wsnet_websiteplus, después de respaldar la vista actual.
-- No modifica trabajadores ni sus códigos. Expone el código que ya asignó Asistencias.
CREATE OR REPLACE SQL SECURITY INVOKER VIEW `trabajadores` AS
SELECT id_trabajador,dni,nombres,apellidos,codigo_trabajador,email,estado,tipo,
       id_cargo,id_agencia,id_supervisor,foto_perfil,fecha_inicio,fecha_fin_contrato
FROM `wsnet_bd_asistencia`.`trabajadores`;

-- Esta comprobación debe mostrar el código WS- real de cada cuenta con código asignado.
SELECT id_trabajador,codigo_trabajador FROM `trabajadores`
WHERE codigo_trabajador IS NOT NULL ORDER BY id_trabajador LIMIT 5;
