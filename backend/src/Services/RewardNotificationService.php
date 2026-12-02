<?php
declare(strict_types=1);

namespace WebSitePlus\Services;

use PDO;
use WebSitePlus\Core\Database;
use WebSitePlus\Push\FcmPushService;

/**
 * Generates deduplicated, persisted notifications for collaborators and authorized admins/owners.
 * Push dispatch uses the real FcmPushService only after transactions commit and never simulates sends.
 */
final class RewardNotificationService
{
    private const MONTHS_ES = [
        1 => 'Enero', 2 => 'Febrero', 3 => 'Marzo', 4 => 'Abril',
        5 => 'Mayo', 6 => 'Junio', 7 => 'Julio', 8 => 'Agosto',
        9 => 'Septiembre', 10 => 'Octubre', 11 => 'Noviembre', 12 => 'Diciembre',
    ];

    public static function formatPeriodEs(string $monthKey): string
    {
        if (!preg_match('/^(20\d{2})-(0[1-9]|1[0-2])$/D', $monthKey, $m)) {
            return $monthKey;
        }
        $monthNum = (int)$m[2];
        return (self::MONTHS_ES[$monthNum] ?? $m[2]) . ' ' . $m[1];
    }

    /** Inserts one deduplicated notification row inside an existing DB connection/transaction. */
    public static function record(
        PDO $db,
        int $workerId,
        string $tipo,
        string $prioridad,
        string $categoria,
        string $titulo,
        string $mensaje,
        ?string $referenciaTipo,
        ?int $referenciaId,
        ?string $referenciaPeriodo,
        string $eventoClave
    ): ?int {
        if ($workerId <= 0 || trim($eventoClave) === '') {
            return null;
        }
        $st = $db->prepare(
            'INSERT IGNORE INTO wp_notificaciones
             (id_trabajador, tipo, prioridad, categoria, titulo, mensaje,
              referencia_tipo, referencia_id, referencia_periodo, evento_clave)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)'
        );
        $st->execute([
            $workerId,
            $tipo,
            $prioridad === 'IMPORTANTE' ? 'IMPORTANTE' : 'NORMAL',
            mb_substr($categoria, 0, 30),
            mb_substr($titulo, 0, 150),
            mb_substr($mensaje, 0, 350),
            $referenciaTipo,
            $referenciaId,
            $referenciaPeriodo,
            mb_substr($eventoClave, 0, 140),
        ]);
        return $st->rowCount() === 1 ? (int)$db->lastInsertId() : null;
    }

    /** Collaborator Event 1: Official monthly ranking is ready. */
    public static function notifyRankingAvailable(PDO $db, string $monthKey, array $workerIds): array
    {
        $created = [];
        $unique = array_values(array_unique(array_filter(array_map('intval', $workerIds), static fn(int $id): bool => $id > 0)));
        foreach ($unique as $workerId) {
            $id = self::record(
                $db,
                $workerId,
                'RANKING_DISPONIBLE',
                'NORMAL',
                'RANKING',
                '¡Tu ranking mensual está disponible!',
                'El período de evaluación ha finalizado. Consulta tu posición y puntuación definitiva.',
                'ranking',
                null,
                $monthKey,
                'ranking_disp:' . $monthKey
            );
            if ($id !== null) $created[] = $id;
        }
        return $created;
    }

    /** Collaborator Event 2: Confirmed award obtained (Important). */
    public static function notifyAwardWon(
        PDO $db,
        int $recognitionId,
        int $workerId,
        string $prizeTitle,
        string $monthKey
    ): array {
        $periodLabel = self::formatPeriodEs($monthKey);
        $id = self::record(
            $db,
            $workerId,
            'PREMIO_GANADO',
            'IMPORTANTE',
            'PREMIOS',
            '¡Felicitaciones! Has ganado un premio',
            'Has obtenido ' . $prizeTitle . ' correspondiente al período ' . $periodLabel . '.',
            'reconocimiento',
            $recognitionId,
            $monthKey,
            'premio_ganado:' . $recognitionId
        );
        return $id !== null ? [$id] : [];
    }

    /** Collaborator Event 3: Delivery registered. */
    public static function notifyAwardDelivered(
        PDO $db,
        int $recognitionId,
        int $workerId,
        string $prizeTitle,
        string $monthKey
    ): array {
        $id = self::record(
            $db,
            $workerId,
            'PREMIO_ENTREGADO',
            'NORMAL',
            'PREMIOS',
            'Entrega de premio registrada',
            'Se ha registrado la entrega de tu reconocimiento ' . $prizeTitle . '.',
            'reconocimiento',
            $recognitionId,
            $monthKey,
            'premio_entregado:' . $recognitionId
        );
        return $id !== null ? [$id] : [];
    }

    /** Collaborator Event 4: Relevant delivery instructions updated. */
    public static function notifyDeliveryUpdated(
        PDO $db,
        int $recognitionId,
        int $workerId,
        string $prizeTitle,
        string $monthKey,
        string $instructions
    ): array {
        $hash = substr(hash('sha256', trim($instructions)), 0, 16);
        $id = self::record(
            $db,
            $workerId,
            'PREMIO_ACTUALIZADO',
            'NORMAL',
            'PREMIOS',
            'Actualización de entrega',
            'Se actualizaron las indicaciones para recibir tu reconocimiento ' . $prizeTitle . '.',
            'reconocimiento',
            $recognitionId,
            $monthKey,
            'premio_upd:' . $recognitionId . ':' . $hash
        );
        return $id !== null ? [$id] : [];
    }

    /**
     * Admin / Authorized Owner Events (resolved purely from real DB permissions):
     * - Cierre mensual completado
     * - Ganadores del período definidos (Important)
     * - Premios pendientes de entrega
     */
    public static function notifyAuthorizedAdminsAfterClose(
        PDO $db,
        string $monthKey,
        int $recognitionsCount,
        int $pendingDeliveriesCount
    ): array {
        $recipients = self::authorizedAdminWorkerIds($db);
        if (!$recipients) return [];
        $periodLabel = self::formatPeriodEs($monthKey);
        $created = [];
        foreach ($recipients as $workerId) {
            $id1 = self::record(
                $db,
                $workerId,
                'CIERRE_MENSUAL',
                'NORMAL',
                'CIERRE',
                'Cierre mensual completado',
                'El ranking definitivo y los resultados del período ' . $periodLabel . ' están disponibles.',
                'ranking_cierre',
                null,
                $monthKey,
                'cierre_completado:' . $monthKey
            );
            if ($id1 !== null) $created[] = $id1;

            if ($recognitionsCount > 0) {
                $pluralRec = $recognitionsCount === 1 ? '1 reconocimiento' : $recognitionsCount . ' reconocimientos';
                $id2 = self::record(
                    $db,
                    $workerId,
                    'GANADORES_DEFINIDOS',
                    'IMPORTANTE',
                    'PREMIOS',
                    'Ganadores del período definidos',
                    'Se han registrado ' . $pluralRec . ' correspondientes a ' . $periodLabel . '.',
                    'ganadores_periodo',
                    null,
                    $monthKey,
                    'ganadores_definidos:' . $monthKey
                );
                if ($id2 !== null) $created[] = $id2;
            }

            if ($pendingDeliveriesCount > 0) {
                $pluralPend = $pendingDeliveriesCount === 1
                    ? 'Tienes 1 premio pendiente de entregar.'
                    : 'Tienes ' . $pendingDeliveriesCount . ' premios pendientes de entregar.';
                $id3 = self::record(
                    $db,
                    $workerId,
                    'PREMIOS_PENDIENTES',
                    'NORMAL',
                    'PREMIOS',
                    'Premios pendientes de entrega',
                    $pluralPend,
                    'entregas_pendientes',
                    null,
                    $monthKey,
                    'premios_pendientes:' . $monthKey
                );
                if ($id3 !== null) $created[] = $id3;
            }
        }
        return $created;
    }

    /**
     * Resolves active workers whose accounts hold real administrative closing/rewards permissions
     * (ranking.cerrar or premios.administrar), accounting for user-level DENEGAR overrides.
     */
    public static function authorizedAdminWorkerIds(PDO $db): array
    {
        $roleIds = $db->query(
            "SELECT DISTINCT rp.id_rol
             FROM wp_rol_permisos rp
             JOIN wp_permisos p ON p.id_permiso = rp.id_permiso
             WHERE p.codigo IN ('ranking.cerrar', 'premios.administrar')
               AND rp.alcance IN ('TODOS', 'AGENCIA')"
        )->fetchAll(PDO::FETCH_COLUMN);

        $userAllow = $db->query(
            "SELECT DISTINCT up.id_usuario
             FROM wp_usuario_permisos up
             JOIN wp_permisos p ON p.id_permiso = up.id_permiso
             WHERE p.codigo IN ('ranking.cerrar', 'premios.administrar')
               AND up.efecto = 'PERMITIR'"
        )->fetchAll(PDO::FETCH_COLUMN);

        $userDeny = $db->query(
            "SELECT up.id_usuario, COUNT(DISTINCT p.codigo) AS denied_count
             FROM wp_usuario_permisos up
             JOIN wp_permisos p ON p.id_permiso = up.id_permiso
             WHERE p.codigo IN ('ranking.cerrar', 'premios.administrar')
               AND up.efecto = 'DENEGAR'
             GROUP BY up.id_usuario"
        )->fetchAll(PDO::FETCH_KEY_PAIR);

        $roleIds = array_values(array_unique(array_map('intval', $roleIds)));
        $userAllow = array_values(array_unique(array_map('intval', $userAllow)));
        if (!$roleIds && !$userAllow) return [];

        $attendance = Database::getAttendanceConnection();
        $clauses = [];
        $params = [];
        if ($roleIds) {
            $clauses[] = 'u.id_rol IN (' . implode(',', array_fill(0, count($roleIds), '?')) . ')';
            $params = array_merge($params, $roleIds);
        }
        if ($userAllow) {
            $clauses[] = 'u.id_usuario IN (' . implode(',', array_fill(0, count($userAllow), '?')) . ')';
            $params = array_merge($params, $userAllow);
        }
        $sql = 'SELECT u.id_usuario, u.id_trabajador
                FROM usuarios u
                JOIN trabajadores t ON t.id_trabajador = u.id_trabajador
                WHERE t.estado = "Activo" AND u.id_trabajador IS NOT NULL AND (' . implode(' OR ', $clauses) . ')';
        $st = $attendance->prepare($sql);
        $st->execute($params);
        $workerIds = [];
        foreach ($st->fetchAll(PDO::FETCH_ASSOC) as $row) {
            $uid = (int)$row['id_usuario'];
            $wid = (int)$row['id_trabajador'];
            if ($wid <= 0) continue;
            if (((int)($userDeny[$uid] ?? 0)) >= 2 && !in_array($uid, $userAllow, true)) {
                continue;
            }
            $workerIds[$wid] = $wid;
        }
        return array_values($workerIds);
    }

    /** Safely dispatches FCM push after commit; never throws and never simulates delivery. */
    public static function dispatchPushBestEffort(array $notificationIds): int
    {
        if (!$notificationIds) return 0;
        try {
            return FcmPushService::dispatchIds($notificationIds);
        } catch (\Throwable $e) {
            error_log('SIGD push dispatch unavailable: ' . get_class($e));
            return 0;
        }
    }
}
