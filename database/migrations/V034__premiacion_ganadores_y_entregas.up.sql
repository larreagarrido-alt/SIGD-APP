-- =====================================================================
-- WebSite+ / SIGD  |  V034  |  Modalidades de premios, ganadores, entregas y notificaciones
-- Reglas:
--   * Aditiva y no destructiva: conserva todos los premios, canjes, rankings y avisos históricos.
--   * Separa vigencia de publicación (inicio_en/fin_en) de período de evaluación (periodo_clave).
--   * Snapshot inmutable de cada premio al momento de asignación (premio_snapshot_json).
--   * Idempotencia estricta por evento_clave en ganadores y notificaciones.
-- =====================================================================

ALTER TABLE wp_premios
  ADD COLUMN modalidad_obtencion ENUM('CANJE_PUNTOS','RANKING_POSICION','CUMPLIMIENTO_METAS','RECONOCIMIENTO_DIRECTO')
    NOT NULL DEFAULT 'CANJE_PUNTOS' AFTER estado_publicacion,
  ADD COLUMN regla_premiacion_json LONGTEXT NULL AFTER destinatarios_json,
  ADD COLUMN periodo_tipo ENUM('MENSUAL') NULL AFTER regla_premiacion_json,
  ADD COLUMN periodo_clave CHAR(7) NULL AFTER periodo_tipo,
  ADD COLUMN cupos_premiacion INT UNSIGNED NULL AFTER periodo_clave,
  ADD COLUMN limite_por_trabajador INT UNSIGNED NULL AFTER cupos_premiacion,
  ADD COLUMN indicaciones_entrega TEXT NULL AFTER limite_por_trabajador,
  ADD COLUMN es_privado TINYINT(1) NOT NULL DEFAULT 0 AFTER indicaciones_entrega,
  ADD CONSTRAINT ck_wpprem_regla_json CHECK (regla_premiacion_json IS NULL OR JSON_VALID(regla_premiacion_json)),
  ADD KEY idx_wpprem_modalidad_periodo (modalidad_obtencion, periodo_clave);

CREATE TABLE IF NOT EXISTS wp_premios_ganadores (
  id_reconocimiento       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  evento_clave            VARCHAR(140) NOT NULL,
  id_premio               INT UNSIGNED NOT NULL,
  id_trabajador           INT(11) NOT NULL,
  periodo_clave           CHAR(7) NOT NULL,
  id_cierre               BIGINT UNSIGNED NULL,
  id_canje                BIGINT UNSIGNED NULL,
  modalidad_obtencion     ENUM('CANJE_PUNTOS','RANKING_POSICION','CUMPLIMIENTO_METAS','RECONOCIMIENTO_DIRECTO') NOT NULL,
  alcance_ranking         ENUM('GENERAL','GRUPO') NULL,
  puesto_definitivo       INT UNSIGNED NULL,
  puntaje_definitivo      DECIMAL(5,2) NULL,
  puntos_periodo          INT UNSIGNED NULL,
  motivo                  VARCHAR(500) NOT NULL,
  observaciones           TEXT NULL,
  indicaciones_entrega    TEXT NULL,
  es_privado              TINYINT(1) NOT NULL DEFAULT 0,
  premio_snapshot_json    LONGTEXT NOT NULL,
  resolucion_empate_json  LONGTEXT NULL,
  estado_entrega          ENUM('PENDIENTE_ENTREGA','ENTREGADO','ANULADO') NOT NULL DEFAULT 'PENDIENTE_ENTREGA',
  asignado_por            INT(11) NOT NULL DEFAULT 0,
  asignado_en             DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  entregado_en            DATETIME NULL,
  entregado_por           INT(11) NULL,
  observaciones_entrega   TEXT NULL,
  id_evidencia_entrega    BIGINT UNSIGNED NULL,
  felicitacion_vista_en   DATETIME NULL,
  actualizado_en          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id_reconocimiento),
  UNIQUE KEY uk_wpg_evento_clave (evento_clave),
  KEY idx_wpg_periodo_estado (periodo_clave, estado_entrega),
  KEY idx_wpg_trabajador_periodo (id_trabajador, periodo_clave, asignado_en),
  KEY idx_wpg_premio (id_premio),
  KEY idx_wpg_cierre (id_cierre),
  KEY idx_wpg_canje (id_canje),
  CONSTRAINT ck_wpg_snapshot_json CHECK (JSON_VALID(premio_snapshot_json)),
  CONSTRAINT ck_wpg_empate_json CHECK (resolucion_empate_json IS NULL OR JSON_VALID(resolucion_empate_json)),
  CONSTRAINT fk_wpg_premio FOREIGN KEY (id_premio) REFERENCES wp_premios (id_premio),
  CONSTRAINT fk_wpg_cierre FOREIGN KEY (id_cierre) REFERENCES wp_ranking_cierres (id_cierre) ON DELETE SET NULL,
  CONSTRAINT fk_wpg_canje FOREIGN KEY (id_canje) REFERENCES wp_canjes (id_canje) ON DELETE SET NULL,
  CONSTRAINT fk_wpg_evidencia FOREIGN KEY (id_evidencia_entrega) REFERENCES wp_archivos (id_archivo) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

ALTER TABLE wp_notificaciones
  MODIFY COLUMN tipo ENUM(
    'KPI_POR_VENCER',
    'KPI_VENCIDO',
    'KPI_REVISADO',
    'PREMIO_DISPONIBLE',
    'CANJE_ACTUALIZADO',
    'AVISO_GENERAL',
    'RANKING_DISPONIBLE',
    'PREMIO_GANADO',
    'PREMIO_ENTREGADO',
    'PREMIO_ACTUALIZADO',
    'CIERRE_MENSUAL',
    'GANADORES_DEFINIDOS',
    'PREMIOS_PENDIENTES'
  ) NOT NULL,
  ADD COLUMN prioridad ENUM('NORMAL','IMPORTANTE') NOT NULL DEFAULT 'NORMAL' AFTER tipo,
  ADD COLUMN categoria VARCHAR(30) NOT NULL DEFAULT 'GENERAL' AFTER prioridad,
  ADD COLUMN referencia_periodo CHAR(7) NULL AFTER referencia_id,
  ADD COLUMN evento_clave VARCHAR(140) NULL AFTER referencia_periodo,
  ADD UNIQUE KEY uk_wpnot_evento_trab (evento_clave, id_trabajador);

INSERT IGNORE INTO wp_migraciones (version, descripcion)
VALUES ('V034', 'Modalidades de premios, ganadores por cierre mensual, entregas y notificaciones');
