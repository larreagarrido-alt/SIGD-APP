-- Un token pertenece a una instalación y a la cuenta que inició sesión allí.
-- La clave privada de Firebase se guarda en websiteplus_backend/config, nunca en SQL.
CREATE TABLE IF NOT EXISTS wp_push_dispositivos (
  id_push BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  device_uid VARCHAR(64) NOT NULL,
  id_usuario INT NOT NULL,
  token VARCHAR(512) NULL,
  token_hash CHAR(64) NULL,
  creado_en DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  actualizado_en DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id_push),
  UNIQUE KEY uk_push_uid (device_uid),
  UNIQUE KEY uk_push_token_hash (token_hash),
  KEY idx_push_usuario (id_usuario)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT IGNORE INTO wp_migraciones (version, descripcion)
VALUES ('V033', 'Tokens FCM por instalacion y cuenta de SIGD');
