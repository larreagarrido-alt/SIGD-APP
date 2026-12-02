-- Los cargos existentes en Asistencias representan las áreas de trabajo de SIGD.
ALTER TABLE wp_premios
  ADD COLUMN destino_tipo ENUM('GENERAL','CARGOS','AGENCIAS','PERSONAS') NOT NULL DEFAULT 'GENERAL' AFTER estado_publicacion,
  ADD COLUMN destinatarios_json LONGTEXT NULL AFTER destino_tipo,
  ADD CONSTRAINT ck_wpprem_destinatarios_json CHECK (destinatarios_json IS NULL OR JSON_VALID(destinatarios_json));

INSERT INTO wp_migraciones (version,descripcion)
VALUES ('V032','Destinatarios de publicaciones de premios por cargo, agencia o trabajador');
