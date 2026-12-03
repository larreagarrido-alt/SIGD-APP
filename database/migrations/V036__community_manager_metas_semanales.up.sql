-- Corrige exclusivamente las metas de Community Manager tras confirmar 20 copys y 20 guiones por semana.
-- Ejecutar una vez después de V035. El horario y los otros cargos no cambian.
SET NAMES utf8mb4;
START TRANSACTION;
UPDATE wp_kpi_definiciones
SET descripcion='Ocho indicadores de cantidad semanal: cuentas 12, publicaciones 20, cronogramas 3, copys 20, guiones 20, campañas ADS 4, coordinación 3 y calidad 6. Revisión con evidencia.'
WHERE codigo='SIGD-OFICIAL-CARGO-13' AND id_cargo_objetivo=13
  AND EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V035')
  AND NOT EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V036');
UPDATE wp_horarios_cargo
SET perfil_json=JSON_SET(perfil_json, '$.goals', JSON_EXTRACT(
  '[{"name":"Cuentas gestionadas","target":"12 por semana","weekly":true,"chipText":"Semanal"},{"name":"Publicaciones de contenidos","target":"20 por semana","weekly":true,"chipText":"Semanal"},{"name":"Cronogramas de publicaciones","target":"3 por semana","weekly":true,"chipText":"Semanal"},{"name":"Copys elaborados","target":"20 por semana","weekly":true,"chipText":"Semanal"},{"name":"Guiones para videos","target":"20 por semana","weekly":true,"chipText":"Semanal"},{"name":"Gestión de campañas ADS","target":"4 por semana","weekly":true,"chipText":"Semanal"},{"name":"Coordinación con clientes","target":"3 por semana","weekly":true,"chipText":"Semanal"},{"name":"Supervisión de calidad de contenidos","target":"6 por semana","weekly":true,"chipText":"Semanal"}]', '$')),
  revision=revision+1, actualizado_en=NOW()
WHERE id_cargo=13 AND EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V035')
  AND NOT EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V036');
UPDATE wp_horarios_plantillas
SET perfil_json=(SELECT perfil_json FROM wp_horarios_cargo WHERE id_cargo=13)
WHERE id_plantilla='community_manager'
  AND EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V035')
  AND NOT EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V036');
INSERT INTO wp_migraciones (version, descripcion)
SELECT 'V036', 'Metas semanales numericas de Community Manager'
WHERE EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V035')
  AND NOT EXISTS (SELECT 1 FROM wp_migraciones WHERE version='V036');
COMMIT;
