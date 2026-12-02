<?php
declare(strict_types=1);

namespace WebSitePlus\Controllers;

use PDO;
use WebSitePlus\Auth\AuditService;
use WebSitePlus\Auth\Authorization;
use WebSitePlus\Core\Config;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\HttpException;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;
use WebSitePlus\Services\MonthlyAwardEngine;
use WebSitePlus\Services\RewardNotificationService;

/**
 * Manages confirmed winners, direct recognitions, prize deliveries, history,
 * and the collaborator's "Mis premios" view + one-time celebration acknowledgement.
 */
final class PremiosGanadoresController
{
    /** GET /api/v1/premios/admin/ganadores */
    public function adminWinners(Request $request, array $session): void
    {
        Authorization::require($session, 'premios.administrar');
        $this->listAdminRecognitions($request, $session, false);
    }

    /** GET /api/v1/premios/admin/historial */
    public function adminHistory(Request $request, array $session): void
    {
        Authorization::require($session, 'premios.administrar');
        $this->listAdminRecognitions($request, $session, true);
    }

    private function listAdminRecognitions(Request $request, array $session, bool $historyMode): void
    {
        $db = Database::getConnection();
        $attendance = Database::getAttendanceConnection();

        $period = $request->getQuery('periodo_clave');
        if ($period !== null && $period !== '') {
            MonthlyAwardEngine::validateMonthKey((string)$period);
        } else {
            $period = null;
        }
        $cargoFilter = filter_var($request->getQuery('id_cargo'), FILTER_VALIDATE_INT) ?: 0;
        $agencyFilter = filter_var($request->getQuery('id_agencia'), FILTER_VALIDATE_INT) ?: 0;
        $workerFilter = filter_var($request->getQuery('id_trabajador'), FILTER_VALIDATE_INT) ?: 0;
        $prizeFilter = filter_var($request->getQuery('id_premio'), FILTER_VALIDATE_INT) ?: 0;
        $modalityFilter = strtoupper(trim((string)($request->getQuery('modalidad') ?? '')));
        $statusFilter = strtoupper(trim((string)($request->getQuery('estado_entrega') ?? '')));
        $searchQuery = mb_strtolower(trim((string)($request->getQuery('q') ?? '')));

        // Available periods (closed months + periods with awards + current month)
        $closedRows = $db->query(
            'SELECT periodo_clave, cerrado_en, participantes, evaluaciones_aprobadas
             FROM wp_ranking_cierres ORDER BY periodo_clave DESC LIMIT 36'
        )->fetchAll(PDO::FETCH_ASSOC);
        $closedMap = [];
        foreach ($closedRows as $cr) {
            $closedMap[(string)$cr['periodo_clave']] = $cr;
        }
        $awardPeriods = $db->query(
            'SELECT DISTINCT periodo_clave FROM wp_premios_ganadores ORDER BY periodo_clave DESC LIMIT 36'
        )->fetchAll(PDO::FETCH_COLUMN);
        $configuredPeriods = $db->query(
            'SELECT DISTINCT periodo_clave FROM wp_premios
             WHERE eliminado_en IS NULL AND periodo_clave IS NOT NULL
             ORDER BY periodo_clave DESC LIMIT 24'
        )->fetchAll(PDO::FETCH_COLUMN);

        $periodSet = [];
        foreach (array_keys($closedMap) as $m) $periodSet[$m] = true;
        foreach ($awardPeriods as $m) $periodSet[(string)$m] = true;
        foreach ($configuredPeriods as $m) $periodSet[(string)$m] = true;
        $periodSet[date('Y-m')] = true;
        $allPeriods = array_keys($periodSet);
        rsort($allPeriods);

        if (!$historyMode && $period === null) {
            // Default to latest closed month if available, otherwise latest period with awards, else current month
            $period = $closedRows ? (string)$closedRows[0]['periodo_clave']
                : ($awardPeriods ? (string)$awardPeriods[0] : date('Y-m'));
        }

        $sql = 'SELECT g.* FROM wp_premios_ganadores g WHERE 1=1';
        $params = [];
        if ($period !== null) {
            $sql .= ' AND g.periodo_clave = ?';
            $params[] = $period;
        }
        if ($workerFilter > 0) {
            $sql .= ' AND g.id_trabajador = ?';
            $params[] = $workerFilter;
        }
        if ($prizeFilter > 0) {
            $sql .= ' AND g.id_premio = ?';
            $params[] = $prizeFilter;
        }
        if (in_array($modalityFilter, ['CANJE_PUNTOS', 'RANKING_POSICION', 'CUMPLIMIENTO_METAS', 'RECONOCIMIENTO_DIRECTO'], true)) {
            $sql .= ' AND g.modalidad_obtencion = ?';
            $params[] = $modalityFilter;
        }
        if (in_array($statusFilter, ['PENDIENTE_ENTREGA', 'ENTREGADO', 'ANULADO'], true)) {
            $sql .= ' AND g.estado_entrega = ?';
            $params[] = $statusFilter;
        }
        $sql .= ' ORDER BY g.periodo_clave DESC,
                           CASE WHEN g.puesto_definitivo IS NULL THEN 999 ELSE g.puesto_definitivo END ASC,
                           g.asignado_en DESC, g.id_reconocimiento DESC
                  LIMIT 300';
        $st = $db->prepare($sql);
        $st->execute($params);
        $rows = $st->fetchAll(PDO::FETCH_ASSOC);

        $workersMap = MonthlyAwardEngine::fetchWorkersMetadata($attendance);
        $usersMap = self::fetchUsersDisplayMap($attendance);

        $items = [];
        $uniqueWinnerIds = [];
        $pendingCount = 0;
        $deliveredCount = 0;

        foreach ($rows as $row) {
            $wid = (int)$row['id_trabajador'];
            $worker = $workersMap[$wid] ?? [];
            if ($cargoFilter > 0 && (int)($worker['id_cargo'] ?? 0) !== $cargoFilter) continue;
            if ($agencyFilter > 0 && (int)($worker['id_agencia'] ?? 0) !== $agencyFilter) continue;

            $fullName = (string)($worker['nombre_completo'] ?? ('Trabajador #' . $wid));
            $realCode = isset($worker['codigo_trabajador']) && trim((string)$worker['codigo_trabajador']) !== ''
                ? trim((string)$worker['codigo_trabajador']) : null;

            if ($searchQuery !== '') {
                $haystack = mb_strtolower($fullName . ' ' . ($realCode ?? '') . ' ' . ($worker['cargo_nombre'] ?? '') . ' ' . ($worker['agencia_nombre'] ?? ''));
                if (!str_contains($haystack, $searchQuery)) continue;
            }

            $formatted = self::formatRecognitionRow($row, $worker, $usersMap, true);
            $items[] = $formatted;

            if ($row['estado_entrega'] !== 'ANULADO') {
                $uniqueWinnerIds[$wid] = true;
                if ($row['estado_entrega'] === 'PENDIENTE_ENTREGA') $pendingCount++;
                elseif ($row['estado_entrega'] === 'ENTREGADO') $deliveredCount++;
            }
        }

        // Check whether any prizes are configured for the selected period (for exact empty-state copy)
        $configuredCount = 0;
        if ($period !== null) {
            $cp = $db->prepare('SELECT COUNT(*) FROM wp_premios WHERE eliminado_en IS NULL AND periodo_clave = ?');
            $cp->execute([$period]);
            $configuredCount = (int)$cp->fetchColumn();
        }

        // Filter catalog
        $cargos = $attendance->query('SELECT id_cargo AS id, nombre FROM cargos WHERE id_cargo <> 1 ORDER BY nombre')->fetchAll(PDO::FETCH_ASSOC);
        $agencias = $attendance->query('SELECT id_agencia AS id, nombre FROM agencias ORDER BY nombre')->fetchAll(PDO::FETCH_ASSOC);
        $workersCatalog = $attendance->query(
            'SELECT t.id_trabajador AS id, CONCAT(t.nombres, " ", t.apellidos) AS nombre,
                    t.codigo_trabajador, c.nombre AS cargo, a.nombre AS agencia
             FROM trabajadores t
             JOIN cargos c ON c.id_cargo = t.id_cargo
             JOIN agencias a ON a.id_agencia = t.id_agencia
             WHERE t.estado = "Activo" AND t.id_cargo <> 1
               AND NOT EXISTS (SELECT 1 FROM usuarios u WHERE u.id_trabajador = t.id_trabajador AND u.id_rol = 1)
             ORDER BY t.nombres, t.apellidos LIMIT 500'
        )->fetchAll(PDO::FETCH_ASSOC);
        $prizesCatalog = $db->query(
            'SELECT id_premio AS id, titulo AS nombre, modalidad_obtencion, periodo_clave
             FROM wp_premios WHERE eliminado_en IS NULL ORDER BY actualizado_en DESC LIMIT 200'
        )->fetchAll(PDO::FETCH_ASSOC);

        $periodsOutput = [];
        foreach ($allPeriods as $m) {
            $periodsOutput[] = [
                'periodo_clave' => $m,
                'etiqueta' => RewardNotificationService::formatPeriodEs($m),
                'cerrado' => isset($closedMap[$m]),
                'cerrado_en' => $closedMap[$m]['cerrado_en'] ?? null,
            ];
        }

        Response::success([
            'periodo_clave' => $period,
            'periodo_etiqueta' => $period !== null ? RewardNotificationService::formatPeriodEs($period) : 'Todos los períodos',
            'periodo_cerrado' => $period !== null && isset($closedMap[$period]),
            'cerrado_en' => $period !== null ? ($closedMap[$period]['cerrado_en'] ?? null) : null,
            'premios_configurados_periodo' => $configuredCount,
            'resumen' => [
                'ganadores_unicos' => count($uniqueWinnerIds),
                'total_premios' => $pendingCount + $deliveredCount,
                'pendientes_entrega' => $pendingCount,
                'entregados' => $deliveredCount,
            ],
            'ganadores' => $items,
            'periodos' => $periodsOutput,
            'filtros_catalogo' => [
                'cargos' => $cargos,
                'agencias' => $agencias,
                'trabajadores' => $workersCatalog,
                'premios' => $prizesCatalog,
            ],
        ]);
    }

    /** POST /api/v1/premios/admin/reconocimientos — Modalidad 4: Reconocimiento directo */
    public function createDirectRecognition(Request $request, array $session): void
    {
        Authorization::require($session, 'premios.administrar');

        $workerId = filter_var($request->input('id_trabajador'), FILTER_VALIDATE_INT);
        $prizeId = filter_var($request->input('id_premio'), FILTER_VALIDATE_INT);
        $reason = trim((string)$request->input('motivo', ''));
        $notes = trim((string)$request->input('observaciones', ''));
        $instructions = trim((string)$request->input('indicaciones_entrega', ''));
        $dateRaw = trim((string)$request->input('fecha', date('Y-m-d')));
        $isPrivate = filter_var($request->input('es_privado', false), FILTER_VALIDATE_BOOLEAN);
        $requestId = trim((string)$request->input('solicitud_id', ''));

        if (!$workerId || $workerId <= 0 || !$prizeId || $prizeId <= 0) {
            Response::error('Trabajador y premio son requeridos', 422, 'VALIDATION_FAILED');
        }
        if (mb_strlen($reason) < 5 || mb_strlen($reason) > 500) {
            Response::error('El motivo del reconocimiento debe tener entre 5 y 500 caracteres', 422, 'VALIDATION_FAILED');
        }
        if (mb_strlen($notes) > 2000 || mb_strlen($instructions) > 2000) {
            Response::error('Las observaciones o indicaciones exceden la longitud permitida', 422, 'VALIDATION_FAILED');
        }
        $dt = \DateTimeImmutable::createFromFormat('!Y-m-d', $dateRaw);
        if (!$dt || $dt->format('Y-m-d') !== $dateRaw) {
            Response::error('Fecha inválida (formato esperado YYYY-MM-DD)', 422, 'VALIDATION_FAILED');
        }
        $periodKey = substr($dateRaw, 0, 7);

        // Validate active non-admin worker (strict admin exclusion)
        $attendance = Database::getAttendanceConnection();
        $adminWorkers = MonthlyAwardEngine::fetchAdminWorkerIds($attendance);
        if (!empty($adminWorkers[$workerId])) {
            Response::error('El administrador no participa en reconocimientos de colaboradores', 403, 'ADMIN_EXCLUDED');
        }
        $stWorker = $attendance->prepare('SELECT id_trabajador, estado, id_cargo FROM trabajadores WHERE id_trabajador = ? LIMIT 1');
        $stWorker->execute([$workerId]);
        $workerRow = $stWorker->fetch(PDO::FETCH_ASSOC);
        if (!$workerRow || $workerRow['estado'] !== 'Activo' || (int)$workerRow['id_cargo'] === 1) {
            Response::error('El trabajador seleccionado no existe o no está activo', 422, 'VALIDATION_FAILED');
        }

        $eventKey = $requestId !== '' && preg_match('/^[A-Za-z0-9_-]{8,64}$/D', $requestId)
            ? 'directo:' . $requestId
            : 'directo:' . bin2hex(random_bytes(16));

        $pushIds = [];
        $created = Database::transaction(function (PDO $db) use (
            $eventKey,
            $prizeId,
            $workerId,
            $periodKey,
            $reason,
            $notes,
            $instructions,
            $dateRaw,
            $isPrivate,
            $session,
            &$pushIds
        ): array {
            $dup = $db->prepare('SELECT id_reconocimiento, estado_entrega FROM wp_premios_ganadores WHERE evento_clave = ? FOR UPDATE');
            $dup->execute([$eventKey]);
            if ($existing = $dup->fetch(PDO::FETCH_ASSOC)) {
                return ['id_reconocimiento' => (int)$existing['id_reconocimiento'], 'duplicado' => true];
            }

            $stPrize = $db->prepare('SELECT * FROM wp_premios WHERE id_premio = ? AND eliminado_en IS NULL FOR UPDATE');
            $stPrize->execute([$prizeId]);
            $prize = $stPrize->fetch(PDO::FETCH_ASSOC);
            if (!$prize) {
                throw new HttpException('Premio no encontrado', 404, 'NOT_FOUND');
            }
            if ((int)$prize['stock_ilimitado'] === 0 && (int)$prize['stock_disponible'] <= 0) {
                throw new HttpException('No hay stock disponible para asignar este premio', 409, 'OUT_OF_STOCK');
            }

            $rule = json_decode((string)($prize['regla_premiacion_json'] ?? '{}'), true) ?: [];
            $finalInstructions = $instructions !== '' ? $instructions : ($prize['indicaciones_entrega'] ?? null);
            $snapshot = MonthlyAwardEngine::buildPrizeSnapshot($prize, $rule, $periodKey);
            $snapshot['indicaciones_entrega'] = $finalInstructions;

            $assignedAt = $dateRaw === date('Y-m-d') ? date('Y-m-d H:i:s') : ($dateRaw . ' 12:00:00');
            $insert = $db->prepare(
                'INSERT INTO wp_premios_ganadores
                 (evento_clave, id_premio, id_trabajador, periodo_clave, id_cierre,
                  modalidad_obtencion, alcance_ranking, puesto_definitivo, puntaje_definitivo,
                  puntos_periodo, motivo, observaciones, indicaciones_entrega, es_privado,
                  premio_snapshot_json, estado_entrega, asignado_por, asignado_en)
                 VALUES (?, ?, ?, ?, NULL, "RECONOCIMIENTO_DIRECTO", NULL, NULL, NULL, NULL, ?, ?, ?, ?, ?, "PENDIENTE_ENTREGA", ?, ?)'
            );
            $insert->execute([
                $eventKey,
                $prizeId,
                $workerId,
                $periodKey,
                $reason,
                $notes !== '' ? $notes : null,
                $finalInstructions,
                $isPrivate || (int)($prize['es_privado'] ?? 0) === 1 ? 1 : 0,
                json_encode($snapshot, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR),
                (int)$session['id_usuario'],
                $assignedAt,
            ]);
            $recId = (int)$db->lastInsertId();

            if ((int)$prize['stock_ilimitado'] === 0) {
                $db->prepare('UPDATE wp_premios SET stock_disponible = GREATEST(0, stock_disponible - 1) WHERE id_premio = ?')
                    ->execute([$prizeId]);
            }

            $pushIds = RewardNotificationService::notifyAwardWon(
                $db,
                $recId,
                $workerId,
                (string)$prize['titulo'],
                $periodKey
            );

            return ['id_reconocimiento' => $recId, 'duplicado' => false, 'premio_titulo' => (string)$prize['titulo']];
        });

        RewardNotificationService::dispatchPushBestEffort($pushIds);
        AuditService::log(
            'premios',
            'reconocimiento_directo_asignado',
            'EXITO',
            (int)$session['id_usuario'],
            $session['username'] ?? null,
            $workerId,
            'wp_premios_ganadores',
            $created['id_reconocimiento'],
            ['id_premio' => $prizeId, 'periodo' => $periodKey]
        );
        Response::success($created, 'Reconocimiento directo registrado');
    }

    /** POST /api/v1/premios/admin/ganadores/{id}/entregar — Idempotent delivery registration */
    public function registerDelivery(Request $request, array $session, int $id): void
    {
        Authorization::require($session, 'premios.administrar');
        if ($id <= 0) Response::error('Reconocimiento inválido', 422, 'VALIDATION_FAILED');

        $notes = trim((string)$request->input('observaciones_entrega', ''));
        if (mb_strlen($notes) > 2000) {
            Response::error('Las observaciones exceden el límite permitido', 422, 'VALIDATION_FAILED');
        }
        $dateInput = trim((string)$request->input('fecha_entrega', ''));
        $deliveredAt = date('Y-m-d H:i:s');
        if ($dateInput !== '') {
            if (preg_match('/^\d{4}-\d{2}-\d{2}$/D', $dateInput)) {
                $dateInput .= ' ' . date('H:i:s');
            }
            $dt = \DateTimeImmutable::createFromFormat('!Y-m-d H:i:s', $dateInput, new \DateTimeZone('America/Lima'));
            if (!$dt || $dt->format('Y-m-d H:i:s') !== $dateInput) {
                Response::error('Fecha de entrega inválida', 422, 'VALIDATION_FAILED');
            }
            $deliveredAt = $dateInput;
        }

        $pushIds = [];
        $updated = Database::transaction(function (PDO $db) use ($id, $deliveredAt, $notes, $session, &$pushIds): array {
            $st = $db->prepare('SELECT * FROM wp_premios_ganadores WHERE id_reconocimiento = ? FOR UPDATE');
            $st->execute([$id]);
            $row = $st->fetch(PDO::FETCH_ASSOC);
            if (!$row) {
                throw new HttpException('Reconocimiento no encontrado', 404, 'NOT_FOUND');
            }
            if ($row['estado_entrega'] === 'ENTREGADO') {
                throw new HttpException('La entrega de este reconocimiento ya fue registrada anteriormente', 409, 'ALREADY_DELIVERED');
            }
            if ($row['estado_entrega'] === 'ANULADO') {
                throw new HttpException('No se puede entregar un reconocimiento anulado', 409, 'INVALID_STATE');
            }

            $db->prepare(
                'UPDATE wp_premios_ganadores
                 SET estado_entrega = "ENTREGADO",
                     entregado_en = ?,
                     entregado_por = ?,
                     observaciones_entrega = ?
                 WHERE id_reconocimiento = ? AND estado_entrega = "PENDIENTE_ENTREGA"'
            )->execute([
                $deliveredAt,
                (int)$session['id_usuario'],
                $notes !== '' ? $notes : null,
                $id,
            ]);

            // Sync wp_canjes if this recognition originated from a point redemption
            if (!empty($row['id_canje'])) {
                $db->prepare(
                    'UPDATE wp_canjes SET estado = "ENTREGADO", fecha_resolucion = ?, resuelto_por = ?
                     WHERE id_canje = ? AND estado IN ("SOLICITADO", "APROBADO")'
                )->execute([$deliveredAt, (int)$session['id_usuario'], (int)$row['id_canje']]);
            }

            $snapshot = json_decode((string)$row['premio_snapshot_json'], true) ?: [];
            $title = (string)($snapshot['titulo'] ?? 'Premio SIGD');
            $pushIds = RewardNotificationService::notifyAwardDelivered(
                $db,
                $id,
                (int)$row['id_trabajador'],
                $title,
                (string)$row['periodo_clave']
            );

            return [
                'id_reconocimiento' => $id,
                'id_trabajador' => (int)$row['id_trabajador'],
                'estado_entrega' => 'ENTREGADO',
                'entregado_en' => $deliveredAt,
                'entregado_por' => (int)$session['id_usuario'],
            ];
        });

        RewardNotificationService::dispatchPushBestEffort($pushIds);
        AuditService::log(
            'premios',
            'premio_entregado',
            'EXITO',
            (int)$session['id_usuario'],
            $session['username'] ?? null,
            $updated['id_trabajador'],
            'wp_premios_ganadores',
            $id
        );
        Response::success($updated, 'Entrega registrada correctamente');
    }

    /** POST /api/v1/premios/admin/ganadores/{id}/evidencia — Optional delivery evidence photo */
    public function uploadDeliveryEvidence(Request $request, array $session, int $id): void
    {
        Authorization::require($session, 'premios.administrar');
        $file = $_FILES['evidencia'] ?? ($_FILES['imagen'] ?? null);
        $max = (int)Config::get('premios.max_image_bytes', 5242880);
        if (
            !is_array($file)
            || ($file['error'] ?? UPLOAD_ERR_NO_FILE) !== UPLOAD_ERR_OK
            || ($file['size'] ?? 0) < 1
            || $file['size'] > $max
            || !is_uploaded_file($file['tmp_name'] ?? '')
        ) {
            Response::error('Evidencia ausente, demasiado grande o subida incompleta', 422, 'INVALID_IMAGE');
        }
        $mime = (new \finfo(FILEINFO_MIME_TYPE))->file($file['tmp_name']);
        $extensions = ['image/jpeg' => 'jpg', 'image/png' => 'png', 'image/webp' => 'webp'];
        if (!isset($extensions[$mime])) {
            Response::error('Formato de imagen no permitido', 422, 'INVALID_IMAGE');
        }
        $dimensions = @getimagesize($file['tmp_name']);
        if (!$dimensions || $dimensions[0] < 1 || $dimensions[1] < 1 || $dimensions[0] > 5000 || $dimensions[1] > 5000 || $dimensions['mime'] !== $mime) {
            Response::error('Dimensiones o contenido inválidos', 422, 'INVALID_IMAGE');
        }

        $uuid = sprintf(
            '%s-%s-4%s-%s-%s',
            bin2hex(random_bytes(4)),
            bin2hex(random_bytes(2)),
            substr(bin2hex(random_bytes(2)), 1),
            bin2hex(random_bytes(2)),
            bin2hex(random_bytes(6))
        );
        $relative = 'entregas/' . $uuid . '.' . $extensions[$mime];
        $root = dirname(__DIR__, 2) . '/storage/entregas';
        if (!is_dir($root) && !mkdir($root, 0700, true) && !is_dir($root)) {
            Response::error('No se pudo preparar el almacenamiento', 500);
        }
        $path = $root . '/' . $uuid . '.' . $extensions[$mime];
        if (!move_uploaded_file($file['tmp_name'], $path)) {
            Response::error('No se pudo guardar la evidencia', 500);
        }
        chmod($path, 0600);

        try {
            $fileId = Database::transaction(function (PDO $db) use ($id, $uuid, $relative, $file, $mime, $path, $session): int {
                $lock = $db->prepare('SELECT id_reconocimiento FROM wp_premios_ganadores WHERE id_reconocimiento = ? FOR UPDATE');
                $lock->execute([$id]);
                if (!$lock->fetchColumn()) {
                    throw new HttpException('Reconocimiento no encontrado', 404, 'NOT_FOUND');
                }
                $st = $db->prepare('INSERT INTO wp_archivos (uuid, ruta_relativa, nombre_original, mime, tamano_bytes, sha256, subido_por) VALUES (?, ?, ?, ?, ?, ?, ?)');
                $st->execute([$uuid, $relative, basename((string)$file['name']), $mime, (int)$file['size'], hash_file('sha256', $path), (int)$session['id_usuario']]);
                $fileId = (int)$db->lastInsertId();
                $db->prepare('UPDATE wp_premios_ganadores SET id_evidencia_entrega = ? WHERE id_reconocimiento = ?')->execute([$fileId, $id]);
                return $fileId;
            });
        } catch (\Throwable $e) {
            @unlink($path);
            throw $e;
        }

        Response::success([
            'id_reconocimiento' => $id,
            'id_evidencia_entrega' => $fileId,
            'evidencia_url' => '/websiteplus-api/api/v1/premios/reconocimientos/' . $id . '/evidencia',
        ]);
    }

    /** PUT /api/v1/premios/admin/ganadores/{id}/indicaciones — Relevant delivery instruction update */
    public function updateDeliveryInstructions(Request $request, array $session, int $id): void
    {
        Authorization::require($session, 'premios.administrar');
        $instructions = trim((string)$request->input('indicaciones_entrega', ''));
        if (mb_strlen($instructions) > 2000) {
            Response::error('Indicaciones demasiado extensas', 422, 'VALIDATION_FAILED');
        }

        $pushIds = [];
        Database::transaction(function (PDO $db) use ($id, $instructions, &$pushIds): void {
            $st = $db->prepare('SELECT * FROM wp_premios_ganadores WHERE id_reconocimiento = ? FOR UPDATE');
            $st->execute([$id]);
            $row = $st->fetch(PDO::FETCH_ASSOC);
            if (!$row) throw new HttpException('Reconocimiento no encontrado', 404, 'NOT_FOUND');
            $old = trim((string)($row['indicaciones_entrega'] ?? ''));
            $db->prepare('UPDATE wp_premios_ganadores SET indicaciones_entrega = ? WHERE id_reconocimiento = ?')
                ->execute([$instructions !== '' ? $instructions : null, $id]);
            // Notify only when relevant instructions actually change and are non-empty
            if ($instructions !== '' && $instructions !== $old && $row['estado_entrega'] === 'PENDIENTE_ENTREGA') {
                $snap = json_decode((string)$row['premio_snapshot_json'], true) ?: [];
                $pushIds = RewardNotificationService::notifyDeliveryUpdated(
                    $db,
                    $id,
                    (int)$row['id_trabajador'],
                    (string)($snap['titulo'] ?? 'Premio SIGD'),
                    (string)$row['periodo_clave'],
                    $instructions
                );
            }
        });
        RewardNotificationService::dispatchPushBestEffort($pushIds);
        Response::success(['id_reconocimiento' => $id, 'indicaciones_entrega' => $instructions !== '' ? $instructions : null]);
    }

    /** GET /api/v1/premios/mis-premios — Collaborator's obtained awards + unviewed celebrations */
    public function ownAwards(Request $request, array $session): void
    {
        $workerId = (int)($session['id_trabajador'] ?? 0);
        if ($workerId <= 0) Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        Authorization::require($session, 'premios.ver', $workerId);

        $db = Database::getConnection();
        $attendance = Database::getAttendanceConnection();

        $st = $db->prepare(
            'SELECT * FROM wp_premios_ganadores
             WHERE id_trabajador = ? AND estado_entrega <> "ANULADO"
             ORDER BY asignado_en DESC, id_reconocimiento DESC LIMIT 200'
        );
        $st->execute([$workerId]);
        $rows = $st->fetchAll(PDO::FETCH_ASSOC);

        $workersMap = MonthlyAwardEngine::fetchWorkersMetadata($attendance);
        $usersMap = self::fetchUsersDisplayMap($attendance);
        $worker = $workersMap[$workerId] ?? [];

        $items = [];
        $unviewed = [];
        $delivered = 0;
        $pending = 0;

        foreach ($rows as $row) {
            $item = self::formatRecognitionRow($row, $worker, $usersMap, false);
            $items[] = $item;
            if ($row['estado_entrega'] === 'ENTREGADO') $delivered++;
            else $pending++;
            if ($row['felicitacion_vista_en'] === null) {
                $unviewed[] = $item;
            }
        }

        Response::success([
            'id_trabajador' => $workerId,
            'resumen' => [
                'premios_obtenidos' => count($items),
                'premios_entregados' => $delivered,
                'pendientes_entrega' => $pending,
            ],
            'reconocimientos' => $items,
            'pendientes_felicitacion' => $unviewed,
        ]);
    }

    /** GET /api/v1/premios/mis-premios/{id} — Authorized detail for a recognition */
    public function awardDetail(Request $request, array $session, int $id): void
    {
        $isAdmin = Authorization::allows($session, 'premios.administrar');
        $workerId = (int)($session['id_trabajador'] ?? 0);
        if (!$isAdmin) {
            Authorization::require($session, 'premios.ver', $workerId);
        }

        $db = Database::getConnection();
        $st = $db->prepare('SELECT * FROM wp_premios_ganadores WHERE id_reconocimiento = ? LIMIT 1');
        $st->execute([$id]);
        $row = $st->fetch(PDO::FETCH_ASSOC);
        if (!$row) Response::error('Reconocimiento no encontrado', 404, 'NOT_FOUND');

        $isOwner = $workerId > 0 && (int)$row['id_trabajador'] === $workerId;
        if (!$isAdmin && !$isOwner) {
            // Private personalized recognitions must NEVER be disclosed to other collaborators
            if ((int)$row['es_privado'] === 1 || $row['estado_entrega'] === 'ANULADO') {
                Response::error('Reconocimiento no disponible', 404, 'NOT_FOUND');
            }
            // Non-private period awards can only be consulted if the caller has ranking.ver
            if (!Authorization::allows($session, 'ranking.ver', (int)$row['id_trabajador'])) {
                Response::error('No autorizado para ver este reconocimiento', 403, 'FORBIDDEN');
            }
        }

        $attendance = Database::getAttendanceConnection();
        $workersMap = MonthlyAwardEngine::fetchWorkersMetadata($attendance);
        $usersMap = self::fetchUsersDisplayMap($attendance);
        $worker = $workersMap[(int)$row['id_trabajador']] ?? [];

        Response::success(self::formatRecognitionRow($row, $worker, $usersMap, $isAdmin));
    }

    /** POST /api/v1/premios/mis-premios/{id}/felicitacion-vista — Marks celebration modal viewed once */
    public function markCelebrationViewed(Request $request, array $session, int $id): void
    {
        $workerId = (int)($session['id_trabajador'] ?? 0);
        if ($workerId <= 0) Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        Authorization::require($session, 'premios.ver', $workerId);

        $db = Database::getConnection();
        $st = $db->prepare(
            'UPDATE wp_premios_ganadores
             SET felicitacion_vista_en = COALESCE(felicitacion_vista_en, NOW())
             WHERE id_reconocimiento = ? AND id_trabajador = ?'
        );
        $st->execute([$id, $workerId]);
        $exists = $db->prepare('SELECT felicitacion_vista_en FROM wp_premios_ganadores WHERE id_reconocimiento = ? AND id_trabajador = ?');
        $exists->execute([$id, $workerId]);
        $seenAt = $exists->fetchColumn();
        if ($seenAt === false) Response::error('Reconocimiento no encontrado', 404, 'NOT_FOUND');
        Response::success(['id_reconocimiento' => $id, 'felicitacion_vista_en' => (string)$seenAt]);
    }

    /** GET /api/v1/premios/reconocimientos/{id}/imagen — Preserves prize image even after publication expires */
    public function recognitionImage(Request $request, array $session, int $id): void
    {
        $this->serveRecognitionFile($session, $id, false);
    }

    /** GET /api/v1/premios/reconocimientos/{id}/evidencia — Delivery evidence image */
    public function deliveryEvidenceImage(Request $request, array $session, int $id): void
    {
        $this->serveRecognitionFile($session, $id, true);
    }

    private function serveRecognitionFile(array $session, int $id, bool $evidence): void
    {
        $isAdmin = Authorization::allows($session, 'premios.administrar');
        $workerId = (int)($session['id_trabajador'] ?? 0);
        if (!$isAdmin) Authorization::require($session, 'premios.ver', $workerId);

        $db = Database::getConnection();
        $st = $db->prepare('SELECT id_trabajador, id_premio, es_privado, estado_entrega, premio_snapshot_json, id_evidencia_entrega FROM wp_premios_ganadores WHERE id_reconocimiento = ? LIMIT 1');
        $st->execute([$id]);
        $row = $st->fetch(PDO::FETCH_ASSOC);
        if (!$row) Response::error('Imagen no disponible', 404, 'NOT_FOUND');

        $isOwner = $workerId > 0 && (int)$row['id_trabajador'] === $workerId;
        if (!$isAdmin && !$isOwner) {
            if ($evidence || (int)$row['es_privado'] === 1 || $row['estado_entrega'] === 'ANULADO') {
                Response::error('Imagen no disponible', 404, 'NOT_FOUND');
            }
        }

        if ($evidence) {
            $fileId = (int)($row['id_evidencia_entrega'] ?? 0);
            $pattern = '#^entregas/[a-f0-9-]{36}\.(jpg|png|webp)$#D';
        } else {
            $snap = json_decode((string)$row['premio_snapshot_json'], true) ?: [];
            $fileId = (int)($snap['id_imagen'] ?? 0);
            if ($fileId <= 0) {
                $p = $db->prepare('SELECT id_imagen FROM wp_premios WHERE id_premio = ?');
                $p->execute([(int)$row['id_premio']]);
                $fileId = (int)$p->fetchColumn();
            }
            $pattern = '#^premios/[a-f0-9-]{36}\.(jpg|png|webp)$#D';
        }
        if ($fileId <= 0) Response::error('Imagen no disponible', 404, 'NOT_FOUND');

        $fst = $db->prepare('SELECT ruta_relativa, mime, tamano_bytes FROM wp_archivos WHERE id_archivo = ? AND eliminado_en IS NULL LIMIT 1');
        $fst->execute([$fileId]);
        $file = $fst->fetch(PDO::FETCH_ASSOC);
        if (!$file || !preg_match($pattern, (string)$file['ruta_relativa'])) {
            Response::error('Imagen no disponible', 404, 'NOT_FOUND');
        }
        $path = dirname(__DIR__, 2) . '/storage/' . $file['ruta_relativa'];
        if (!is_file($path) || filesize($path) !== (int)$file['tamano_bytes']) {
            Response::error('Imagen no disponible', 404, 'NOT_FOUND');
        }
        header('Content-Type: ' . $file['mime']);
        header('Content-Length: ' . $file['tamano_bytes']);
        header('Cache-Control: private, no-store');
        header('X-Content-Type-Options: nosniff');
        readfile($path);
        exit;
    }

    private static function formatRecognitionRow(array $row, array $worker, array $usersMap, bool $adminView): array
    {
        $snap = json_decode((string)($row['premio_snapshot_json'] ?? '{}'), true) ?: [];
        $recId = (int)$row['id_reconocimiento'];
        $hasImage = !empty($snap['id_imagen']);
        $hasEvidence = !empty($row['id_evidencia_entrega']);
        $realCode = isset($worker['codigo_trabajador']) && trim((string)$worker['codigo_trabajador']) !== ''
            ? trim((string)$worker['codigo_trabajador']) : null;

        $assignedBy = (int)($row['asignado_por'] ?? 0);
        $deliveredBy = !empty($row['entregado_por']) ? (int)$row['entregado_por'] : null;

        $out = [
            'id_reconocimiento' => $recId,
            'id_premio' => (int)$row['id_premio'],
            'id_trabajador' => (int)$row['id_trabajador'],
            'nombre_completo' => (string)($worker['nombre_completo'] ?? ''),
            'codigo_trabajador' => $realCode,
            'cargo_nombre' => (string)($worker['cargo_nombre'] ?? ''),
            'agencia_nombre' => (string)($worker['agencia_nombre'] ?? ''),
            'id_cargo' => (int)($worker['id_cargo'] ?? 0),
            'id_agencia' => (int)($worker['id_agencia'] ?? 0),
            'foto_perfil' => $worker['foto_perfil'] ?? null,
            'foto_url' => '/websiteplus-api/api/v1/personal/' . (int)$row['id_trabajador'] . '/foto',
            'periodo_clave' => (string)$row['periodo_clave'],
            'periodo_etiqueta' => RewardNotificationService::formatPeriodEs((string)$row['periodo_clave']),
            'modalidad_obtencion' => (string)$row['modalidad_obtencion'],
            'alcance_ranking' => $row['alcance_ranking'],
            'puesto_definitivo' => $row['puesto_definitivo'] !== null ? (int)$row['puesto_definitivo'] : null,
            'puntaje_definitivo' => $row['puntaje_definitivo'] !== null ? (float)$row['puntaje_definitivo'] : null,
            'puntos_periodo' => $row['puntos_periodo'] !== null ? (int)$row['puntos_periodo'] : null,
            'premio_titulo' => (string)($snap['titulo'] ?? ''),
            'premio_descripcion' => (string)($snap['descripcion'] ?? ''),
            'premio_imagen_url' => $hasImage ? '/websiteplus-api/api/v1/premios/reconocimientos/' . $recId . '/imagen' : null,
            'motivo' => (string)$row['motivo'],
            'observaciones' => $row['observaciones'],
            'indicaciones_entrega' => $row['indicaciones_entrega'] ?? ($snap['indicaciones_entrega'] ?? null),
            'es_privado' => (int)$row['es_privado'] === 1,
            'estado_entrega' => (string)$row['estado_entrega'],
            'asignado_en' => (string)$row['asignado_en'],
            'entregado_en' => $row['entregado_en'],
            'observaciones_entrega' => $row['observaciones_entrega'],
            'evidencia_url' => $hasEvidence ? '/websiteplus-api/api/v1/premios/reconocimientos/' . $recId . '/evidencia' : null,
            'felicitacion_vista_en' => $row['felicitacion_vista_en'],
        ];

        if ($adminView) {
            $out['asignado_por'] = $assignedBy;
            $out['asignado_por_nombre'] = $assignedBy > 0 ? ($usersMap[$assignedBy] ?? 'Administrador') : 'Cierre oficial SIGD';
            $out['entregado_por'] = $deliveredBy;
            $out['entregado_por_nombre'] = $deliveredBy !== null ? ($usersMap[$deliveredBy] ?? 'Administrador') : null;
            $out['resolucion_empate'] = !empty($row['resolucion_empate_json'])
                ? json_decode((string)$row['resolucion_empate_json'], true) : null;
        }
        return $out;
    }

    private static function fetchUsersDisplayMap(PDO $attendance): array
    {
        $rows = $attendance->query(
            'SELECT u.id_usuario,
                    COALESCE(NULLIF(TRIM(CONCAT(t.nombres, " ", t.apellidos)), ""), u.username) AS nombre
             FROM usuarios u
             LEFT JOIN trabajadores t ON t.id_trabajador = u.id_trabajador'
        )->fetchAll(PDO::FETCH_ASSOC);
        $map = [];
        foreach ($rows as $row) {
            $map[(int)$row['id_usuario']] = (string)$row['nombre'];
        }
        return $map;
    }
}
