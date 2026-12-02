-- Produccion wsnet_websiteplus. Exportar un respaldo actual antes de ejecutar.
-- Reparacion limitada a la ficha #15 confirmada por el identificador de envio.
-- No aprueba evaluaciones ni otorga puntos.
SET NAMES utf8mb4;
START TRANSACTION;

SET @ficha_original := (
  SELECT COUNT(*) FROM wp_kpi_formularios_detalle f
  WHERE f.id_detalle=15 AND f.id_trabajador=12 AND f.id_cargo=6
    AND BINARY f.tipo_formulario='PROGRAMACION'
    AND BINARY f.registro_uid IN (
      'aa9ee87b-3c1c-329d-9851-464c70d349cb',
      '6910766c-7854-385e-9f4a-77e242bec93f',
      '8d6537d7-df8f-31aa-8378-3d5848eb385f'
    )
    AND JSON_UNQUOTE(JSON_EXTRACT(f.payload_json,'$.fecha'))='02 / 12 / 2026'
    AND COALESCE(NULLIF(JSON_UNQUOTE(JSON_EXTRACT(f.payload_json,'$.turno')),'null'),'')=''
    AND BINARY f.payload_sha256=BINARY SHA2(f.payload_json,256)
    AND NOT EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l WHERE l.id_detalle=f.id_detalle)
);

SET @nuevo_payload := (
  SELECT JSON_SET(f.payload_json,'$.turno','Turno Mañana (08:00 AM - 01:30 PM)')
  FROM wp_kpi_formularios_detalle f
  WHERE f.id_detalle=15 AND @ficha_original=1
);

UPDATE wp_kpi_formularios_detalle f
SET f.payload_json=@nuevo_payload,
    f.payload_sha256=SHA2(@nuevo_payload,256)
WHERE f.id_detalle=15 AND f.id_trabajador=12 AND f.id_cargo=6
  AND BINARY f.tipo_formulario='PROGRAMACION' AND @ficha_original=1
  AND BINARY f.payload_sha256=BINARY SHA2(f.payload_json,256)
  AND COALESCE(NULLIF(JSON_UNQUOTE(JSON_EXTRACT(f.payload_json,'$.turno')),'null'),'')=''
  AND NOT EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l WHERE l.id_detalle=f.id_detalle);
SET @ficha_corregida := ROW_COUNT();

-- La configuracion de produccion es EMPRESA. El ranking solo incluye
-- evaluaciones aprobadas y excluye a administradores en RankingController.
INSERT IGNORE INTO wp_rol_permisos (id_rol,id_permiso,alcance)
SELECT r.id_rol,p.id_permiso,'TODOS'
FROM (SELECT 5 AS id_rol UNION ALL SELECT 6 AS id_rol) r
JOIN wp_permisos p ON p.codigo='ranking.ver'
WHERE EXISTS (SELECT 1 FROM wp_configuracion c
              WHERE c.clave='ranking_visibilidad' AND c.valor='EMPRESA');
SET @permisos_agregados := ROW_COUNT();
COMMIT;

SELECT @ficha_corregida AS ficha_corregida,
       @permisos_agregados AS permisos_agregados,
       (SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json,'$.turno'))
        FROM wp_kpi_formularios_detalle WHERE id_detalle=15) AS turno_ficha,
       (SELECT COUNT(*) FROM wp_rol_permisos rp JOIN wp_permisos p USING(id_permiso)
        WHERE p.codigo='ranking.ver' AND rp.id_rol IN (5,6)
          AND rp.alcance='TODOS') AS roles_con_ranking_empresa;
