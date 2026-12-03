<?php
declare(strict_types=1);

namespace WebSitePlus\Services;

use PDO;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\HttpException;
use WebSitePlus\Auth\KpiLaborCalendar;
use WebSitePlus\Kpi\MonthlyRankingScore;

/**
 * Core awarding & monthly-closing engine for SIGD.
 *
 * Strict invariants:
 * - Admins / Gerencia (id_cargo = 1 or usuarios.id_rol = 1) are NEVER eligible for competitive
 *   ranking, podium, ranking awards, or goal awards. Their personal KPIs remain intact.
 * - Psychological / wellness tables are NEVER read or used for ranking or award eligibility.
 * - Ties are NEVER broken arbitrarily by worker ID, name, or arrival order; if tied workers
 *   exceed available slots, a documented admin resolution is required.
 * - Preview performs ZERO database writes and sends ZERO notifications.
 * - Close executes atomically in a transaction; notifications are persisted with unique event keys
 *   and push is dispatched only after commit.
 */
final class MonthlyAwardEngine
{
    public static function validateMonthKey(string $month): void
    {
        if (preg_match('/^20\d{2}-(0[1-9]|1[0-2])$/D', $month) !== 1) {
            throw new HttpException('Período mensual inválido (formato esperado YYYY-MM)', 422, 'VALIDATION_FAILED');
        }
    }

    /** Read-only dry-run preview before closing. Makes zero DB writes and sends zero notices. */
    public static function preview(string $month, ?array $tieResolutions = null): array
    {
        self::validateMonthKey($month);
        $db = Database::getConnection();
        $attendance = Database::getAttendanceConnection();

        $closedRow = self::fetchClosedRecord($db, $month);
        $policy = self::fetchPolicy($db, $month);
        $evalSummary = self::collectEvaluations($db, $attendance, $month, false);
        $prizes = self::fetchPeriodPrizes($db, $month, false);
        $workersMap = self::fetchWorkersMetadata($attendance);
        $adminWorkers = self::fetchAdminWorkerIds($attendance);

        $ranking = $evalSummary['ranking'];
        foreach ($ranking as &$entry) {
            $meta = $workersMap[$entry['id_trabajador']] ?? [];
            $entry['nombre_completo'] = $meta['nombre_completo'] ?? ('Trabajador #' . $entry['id_trabajador']);
            $entry['codigo_trabajador'] = $meta['codigo_trabajador'] ?? null;
            $entry['cargo_nombre'] = $meta['cargo_nombre'] ?? '';
            $entry['agencia_nombre'] = $meta['agencia_nombre'] ?? '';
            $entry['foto_perfil'] = $meta['foto_perfil'] ?? null;
            $entry['id_cargo'] = (int)($meta['id_cargo'] ?? 0);
            $entry['id_agencia'] = (int)($meta['id_agencia'] ?? 0);
        }
        unset($entry);

        $resolvedPlan = self::evaluateAwardsPlan(
            $month,
            $ranking,
            $prizes,
            $workersMap,
            $adminWorkers,
            $tieResolutions ?? []
        );

        $blockers = [];
        if ($closedRow !== null) {
            $blockers[] = ['tipo' => 'YA_CERRADO', 'mensaje' => 'El período ' . $month . ' ya cuenta con un cierre oficial.'];
        }
        if ($month >= date('Y-m')) {
            $blockers[] = ['tipo' => 'MES_EN_CURSO', 'mensaje' => 'Solo puede cerrarse oficialmente un mes concluido.'];
        }
        if (!$policy || !(int)$policy['comparacion_cargos_aprobada']) {
            $blockers[] = ['tipo' => 'POLITICA_PENDIENTE', 'mensaje' => 'Falta aprobar la regla de comparación entre cargos para este período.'];
        }
        if ($evalSummary['unreviewed_reports'] > 0) {
            $blockers[] = [
                'tipo' => 'REPORTES_SIN_REVISAR',
                'mensaje' => 'Hay ' . $evalSummary['unreviewed_reports'] . ' reporte(s) KPI recibidos sin revisar en este período.',
                'cantidad' => $evalSummary['unreviewed_reports'],
            ];
        }
        if ($evalSummary['pending_or_tampered'] > 0) {
            $blockers[] = [
                'tipo' => 'EVALUACIONES_PENDIENTES',
                'mensaje' => 'Existen ' . $evalSummary['pending_or_tampered'] . ' evaluación(es) pendientes de aprobación o con reportes modificados.',
                'cantidad' => $evalSummary['pending_or_tampered'],
            ];
        }
        if ($evalSummary['total_evaluations'] === 0) {
            $blockers[] = ['tipo' => 'SIN_EVALUACIONES', 'mensaje' => 'No existen evaluaciones oficiales vinculadas a reportes para este período.'];
        }
        foreach ($resolvedPlan['conflictos'] as $conflict) {
            $blockers[] = $conflict;
        }

        return [
            'periodo_clave' => $month,
            'periodo_etiqueta' => RewardNotificationService::formatPeriodEs($month),
            'ya_cerrado' => $closedRow !== null,
            'cerrado_en' => $closedRow['cerrado_en'] ?? null,
            'puede_cerrar' => count($blockers) === 0,
            'politica_aprobada' => $policy !== null && (int)$policy['comparacion_cargos_aprobada'] === 1,
            'evaluaciones' => [
                'trabajadores_evaluados' => count($ranking),
                'evaluaciones_totales' => $evalSummary['total_evaluations'],
                'evaluaciones_aprobadas' => $evalSummary['approved_count'],
                'evaluaciones_observadas' => $evalSummary['observed_count'],
                'evaluaciones_pendientes' => $evalSummary['pending_or_tampered'],
                'reportes_sin_revisar' => $evalSummary['unreviewed_reports'],
            ],
            'ranking_calculado' => $ranking,
            'premios_configurados' => array_map(static function (array $p): array {
                return [
                    'id_premio' => (int)$p['id_premio'],
                    'titulo' => (string)$p['titulo'],
                    'modalidad_obtencion' => (string)$p['modalidad_obtencion'],
                    'destino_tipo' => (string)$p['destino_tipo'],
                    'periodo_clave' => $p['periodo_clave'],
                    'stock_ilimitado' => (int)$p['stock_ilimitado'] === 1,
                    'stock_disponible' => (int)$p['stock_disponible'],
                    'cupos_premiacion' => $p['cupos_premiacion'] !== null ? (int)$p['cupos_premiacion'] : null,
                    'regla_premiacion' => self::decodeJsonObj($p['regla_premiacion_json'] ?? null),
                ];
            }, $prizes),
            'posibles_ganadores' => $resolvedPlan['candidatos'],
            'conflictos' => $resolvedPlan['conflictos'],
            'bloqueos' => $blockers,
        ];
    }

    /**
     * Executes official monthly closing + definitive ranking snapshot + automatic award recording
     * + deduplicated notifications inside a single DB transaction.
     */
    public static function executeClose(
        string $month,
        int $actorUserId,
        array $tieResolutions = [],
        bool $allowAutoPolicy = false
    ): array {
        self::validateMonthKey($month);
        if ($month >= date('Y-m')) {
            throw new HttpException('Solo puede cerrarse oficialmente un mes concluido', 422, 'VALIDATION_FAILED');
        }

        $attendance = Database::getAttendanceConnection();
        $workersMap = self::fetchWorkersMetadata($attendance);
        $adminWorkers = self::fetchAdminWorkerIds($attendance);

        $notificationsToPush = [];
        $result = Database::transaction(function (PDO $db) use (
            $month,
            $actorUserId,
            $tieResolutions,
            $allowAutoPolicy,
            $attendance,
            $workersMap,
            $adminWorkers,
            &$notificationsToPush
        ): array {
            $existing = $db->prepare('SELECT id_cierre FROM wp_ranking_cierres WHERE periodo_clave = ? FOR UPDATE');
            $existing->execute([$month]);
            if ($existing->fetchColumn()) {
                throw new HttpException('El período ' . $month . ' ya fue cerrado oficialmente', 409, 'ALREADY_CLOSED');
            }

            if ($allowAutoPolicy) {
                $db->prepare(
                    'INSERT IGNORE INTO wp_ranking_politicas
                     (periodo_clave, formula, comparacion_cargos_aprobada, justificacion, aprobado_por)
                     VALUES (?, "PROMEDIO_PONDERADO", 1, ?, 0)'
                )->execute([
                    $month,
                    'Regla SIGD: promedio de dias KPI exigibles; dias sin entrega cuentan 0 y permisos aprobados quedan excluidos. Empates comparten puesto.',
                ]);
            }

            $policyStmt = $db->prepare('SELECT * FROM wp_ranking_politicas WHERE periodo_clave = ? FOR UPDATE');
            $policyStmt->execute([$month]);
            $policy = $policyStmt->fetch(PDO::FETCH_ASSOC);
            if (!$policy || !(int)$policy['comparacion_cargos_aprobada']) {
                throw new HttpException('Falta aprobar la regla de comparación entre cargos', 409, 'POLICY_REQUIRED');
            }

            $evalSummary = self::collectEvaluations($db, $attendance, $month, true);
            if ($allowAutoPolicy && $evalSummary['unreviewed_reports'] > 0) {
                throw new HttpException('Hay reportes sin revisar en el período', 409, 'UNREVIEWED_REPORTS');
            }
            if ($evalSummary['total_evaluations'] === 0) {
                throw new HttpException('No existen evaluaciones oficiales vinculadas a reportes', 409, 'NO_EVALUATIONS');
            }
            if ($evalSummary['pending_or_tampered'] > 0) {
                throw new HttpException('Hay evaluaciones pendientes o reportes modificados', 409, 'PENDING_EVALUATIONS');
            }

            $ranking = $evalSummary['ranking'];
            foreach ($ranking as &$entry) {
                $meta = $workersMap[$entry['id_trabajador']] ?? [];
                $entry['nombre_completo'] = $meta['nombre_completo'] ?? ('Trabajador #' . $entry['id_trabajador']);
                $entry['codigo_trabajador'] = $meta['codigo_trabajador'] ?? null;
                $entry['cargo_nombre'] = $meta['cargo_nombre'] ?? '';
                $entry['agencia_nombre'] = $meta['agencia_nombre'] ?? '';
                $entry['id_cargo'] = (int)($meta['id_cargo'] ?? 0);
                $entry['id_agencia'] = (int)($meta['id_agencia'] ?? 0);
            }
            unset($entry);

            $prizes = self::fetchPeriodPrizes($db, $month, true);
            $plan = self::evaluateAwardsPlan($month, $ranking, $prizes, $workersMap, $adminWorkers, $tieResolutions);
            if (!empty($plan['conflictos'])) {
                throw new HttpException(
                    'Existen conflictos de empate o disponibilidad que requieren resolución documentada antes de cerrar el período.',
                    409,
                    'AWARD_CONFLICTS_PENDING'
                );
            }

            $digest = hash('sha256', json_encode($evalSummary['raw_evaluations'], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES));
            $insertClose = $db->prepare(
                'INSERT INTO wp_ranking_cierres
                 (periodo_clave, id_politica, evaluaciones_aprobadas, participantes, origen_sha256, cerrado_por)
                 VALUES (?, ?, ?, ?, ?, ?)'
            );
            $insertClose->execute([
                $month,
                (int)$policy['id_politica'],
                $evalSummary['approved_count'],
                count($ranking),
                $digest,
                $actorUserId,
            ]);
            $closeId = (int)$db->lastInsertId();

            $insertRank = $db->prepare(
                'INSERT INTO wp_ranking_historico
                 (periodo_tipo, periodo_clave, id_trabajador, puntos_kpi_periodo, porcentaje_cumplimiento,
                  kpis_asignados, kpis_aprobados, puesto, medalla, cerrado_por)
                 VALUES ("MENSUAL", ?, ?, ?, ?, ?, ?, ?, ?, ?)'
            );
            $rankedWorkerIds = [];
            foreach ($ranking as $row) {
                $medal = match ((int)$row['puesto']) {
                    1 => 'ORO',
                    2 => 'PLATA',
                    3 => 'BRONCE',
                    default => 'NINGUNA',
                };
                $insertRank->execute([
                    $month,
                    $row['id_trabajador'],
                    $row['puntos_kpi_periodo'],
                    $row['porcentaje_cumplimiento'],
                    $row['kpis_asignados'],
                    $row['kpis_aprobados'],
                    $row['puesto'],
                    $medal,
                    $actorUserId,
                ]);
                $rankedWorkerIds[] = (int)$row['id_trabajador'];
            }

            $insertAward = $db->prepare(
                'INSERT IGNORE INTO wp_premios_ganadores
                 (evento_clave, id_premio, id_trabajador, periodo_clave, id_cierre,
                  modalidad_obtencion, alcance_ranking, puesto_definitivo, puntaje_definitivo,
                  puntos_periodo, motivo, indicaciones_entrega, es_privado,
                  premio_snapshot_json, resolucion_empate_json, estado_entrega, asignado_por)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, "PENDIENTE_ENTREGA", ?)'
            );
            $decStock = $db->prepare(
                'UPDATE wp_premios
                 SET stock_disponible = GREATEST(0, stock_disponible - 1)
                 WHERE id_premio = ? AND stock_ilimitado = 0 AND stock_disponible > 0'
            );

            $recordedAwards = [];
            $uniqueWinners = [];
            foreach ($plan['candidatos'] as $cand) {
                $insertAward->execute([
                    $cand['evento_clave'],
                    $cand['id_premio'],
                    $cand['id_trabajador'],
                    $month,
                    $closeId,
                    $cand['modalidad_obtencion'],
                    $cand['alcance_ranking'],
                    $cand['puesto_definitivo'],
                    $cand['puntaje_definitivo'],
                    $cand['puntos_periodo'],
                    $cand['motivo'],
                    $cand['indicaciones_entrega'],
                    $cand['es_privado'] ? 1 : 0,
                    json_encode($cand['premio_snapshot'], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR),
                    $cand['resolucion_empate'] !== null
                        ? json_encode($cand['resolucion_empate'], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR)
                        : null,
                    $actorUserId,
                ]);
                if ($insertAward->rowCount() === 1) {
                    $recId = (int)$db->lastInsertId();
                    if (!$cand['stock_ilimitado']) {
                        $decStock->execute([$cand['id_premio']]);
                    }
                    $uniqueWinners[$cand['id_trabajador']] = true;
                    $recordedAwards[] = [
                        'id_reconocimiento' => $recId,
                        'id_premio' => $cand['id_premio'],
                        'premio_titulo' => $cand['premio_titulo'],
                        'id_trabajador' => $cand['id_trabajador'],
                        'nombre_completo' => $cand['nombre_completo'],
                        'modalidad_obtencion' => $cand['modalidad_obtencion'],
                        'puesto_definitivo' => $cand['puesto_definitivo'],
                        'puntaje_definitivo' => $cand['puntaje_definitivo'],
                        'estado_entrega' => 'PENDIENTE_ENTREGA',
                    ];
                    $notificationsToPush = array_merge(
                        $notificationsToPush,
                        RewardNotificationService::notifyAwardWon(
                            $db,
                            $recId,
                            (int)$cand['id_trabajador'],
                            (string)$cand['premio_titulo'],
                            $month
                        )
                    );
                }
            }

            // Collaborator ranking-available notices (for all non-admin ranked participants)
            if ($rankedWorkerIds) {
                $notificationsToPush = array_merge(
                    $notificationsToPush,
                    RewardNotificationService::notifyRankingAvailable($db, $month, $rankedWorkerIds)
                );
            }

            // Authorized admin/owner notices (close completed, winners defined, pending deliveries)
            $pendingCountStmt = $db->prepare(
                'SELECT COUNT(*) FROM wp_premios_ganadores WHERE periodo_clave = ? AND estado_entrega = "PENDIENTE_ENTREGA"'
            );
            $pendingCountStmt->execute([$month]);
            $pendingTotal = (int)$pendingCountStmt->fetchColumn();

            $notificationsToPush = array_merge(
                $notificationsToPush,
                RewardNotificationService::notifyAuthorizedAdminsAfterClose(
                    $db,
                    $month,
                    count($recordedAwards),
                    $pendingTotal
                )
            );

            return [
                'id_cierre' => $closeId,
                'periodo_clave' => $month,
                'participantes' => count($ranking),
                'evaluaciones_aprobadas' => $evalSummary['approved_count'],
                'origen_sha256' => $digest,
                'ganadores_unicos' => count($uniqueWinners),
                'reconocimientos_registrados' => count($recordedAwards),
                'pendientes_entrega' => $pendingTotal,
                'reconocimientos' => $recordedAwards,
            ];
        });

        // Dispatch real FCM push ONLY after commit succeeds (never simulates)
        $result['notificaciones_generadas'] = count($notificationsToPush);
        $result['notificaciones_push_enviadas'] = RewardNotificationService::dispatchPushBestEffort($notificationsToPush);
        return $result;
    }

    /** Safe auto-close helper used by KpiMonthlyAutoClose: skips silently on unresolved conflicts. */
    public static function tryAutoClose(string $month): bool
    {
        try {
            self::executeClose($month, 0, [], true);
            return true;
        } catch (HttpException $expected) {
            return false;
        }
    }

    /**
     * Pure deterministic award evaluation logic (unit-testable without database!).
     * Never breaks ties arbitrarily by worker ID, name, or arrival order.
     *
     * @param array<int,array<string,mixed>> $ranking
     * @param array<int,array<string,mixed>> $prizes
     * @param array<int,array<string,mixed>> $workersMap
     * @param array<int,bool> $adminWorkers
     * @param array<int|string,array<string,mixed>> $tieResolutions Map keyed by id_premio
     */
    public static function evaluateAwardsPlan(
        string $month,
        array $ranking,
        array $prizes,
        array $workersMap,
        array $adminWorkers,
        array $tieResolutions = []
    ): array {
        $candidatos = [];
        $conflictos = [];

        // Normalize resolutions keyed by int id_premio
        $resolutionsByPrize = [];
        foreach ($tieResolutions as $k => $res) {
            if (!is_array($res)) continue;
            $pid = isset($res['id_premio']) ? (int)$res['id_premio'] : (int)$k;
            if ($pid > 0) $resolutionsByPrize[$pid] = $res;
        }

        foreach ($prizes as $prize) {
            $prizeId = (int)$prize['id_premio'];
            $modality = (string)$prize['modalidad_obtencion'];
            if (!in_array($modality, ['RANKING_POSICION', 'CUMPLIMIENTO_METAS'], true)) {
                continue;
            }
            $rule = is_array($prize['regla_premiacion'] ?? null)
                ? $prize['regla_premiacion']
                : self::decodeJsonObj($prize['regla_premiacion_json'] ?? null);
            $destType = (string)($prize['destino_tipo'] ?? 'GENERAL');
            $destIds = is_array($prize['destinatarios'] ?? null)
                ? $prize['destinatarios']
                : (json_decode((string)($prize['destinatarios_json'] ?? '[]'), true) ?: []);
            $destIds = array_map('intval', $destIds);

            $stockUnlimited = (int)($prize['stock_ilimitado'] ?? 1) === 1;
            $stockAvailable = (int)($prize['stock_disponible'] ?? 0);
            $cupos = isset($prize['cupos_premiacion']) && $prize['cupos_premiacion'] !== null
                ? (int)$prize['cupos_premiacion'] : null;

            $effectiveSlots = null; // null = unlimited
            if (!$stockUnlimited) {
                $effectiveSlots = max(0, $stockAvailable);
            }
            if ($cupos !== null && $cupos >= 0) {
                $effectiveSlots = $effectiveSlots === null ? $cupos : min($effectiveSlots, $cupos);
            }

            // Filter ranking participants to active non-admin workers matching recipients
            $eligiblePool = [];
            foreach ($ranking as $row) {
                $wid = (int)$row['id_trabajador'];
                if (!empty($adminWorkers[$wid])) continue;
                $meta = $workersMap[$wid] ?? $row;
                if (($meta['estado'] ?? 'Activo') !== 'Activo') continue;
                if ((int)($meta['id_cargo'] ?? 0) === 1) continue;
                if (!self::matchesRecipients($destType, $destIds, $meta, $wid)) continue;
                $eligiblePool[] = $row;
            }

            if (!$eligiblePool) continue;

            $snapshot = self::buildPrizeSnapshot($prize, $rule, $month);
            $esPrivado = (int)($prize['es_privado'] ?? 0) === 1 || $destType === 'PERSONAS';
            $indicaciones = isset($prize['indicaciones_entrega']) && trim((string)$prize['indicaciones_entrega']) !== ''
                ? trim((string)$prize['indicaciones_entrega']) : null;

            if ($modality === 'RANKING_POSICION') {
                $positions = $rule['posiciones'] ?? [1];
                if (!is_array($positions) || !$positions) $positions = [1];
                $positions = array_values(array_unique(array_filter(array_map('intval', $positions), static fn(int $p): bool => $p > 0)));
                sort($positions);

                $scope = strtoupper((string)($rule['alcance_ranking'] ?? ($destType === 'GENERAL' ? 'GENERAL' : 'GRUPO')));
                if (!in_array($scope, ['GENERAL', 'GRUPO'], true)) $scope = 'GENERAL';

                // Recompute competition ranks for GRUPO using the approved percentage.
                $scoredPool = $eligiblePool;
                if ($scope === 'GRUPO') {
                    usort($scoredPool, static fn(array $a, array $b): int =>
                        (float)$b['porcentaje_cumplimiento'] <=> (float)$a['porcentaje_cumplimiento']
                    );
                    $prevKey = null;
                    $grpPos = 0;
                    foreach ($scoredPool as $idx => &$item) {
                        $scoreKey = number_format((float)$item['porcentaje_cumplimiento'], 2, '.', '');
                        if ($scoreKey !== $prevKey) {
                            $grpPos = $idx + 1;
                            $prevKey = $scoreKey;
                        }
                        $item['puesto_efectivo'] = $grpPos;
                    }
                    unset($item);
                } else {
                    foreach ($scoredPool as &$item) {
                        $item['puesto_efectivo'] = (int)$item['puesto'];
                    }
                    unset($item);
                }

                // Group matching candidates by their effective rank
                $byRank = [];
                foreach ($scoredPool as $item) {
                    $pos = (int)$item['puesto_efectivo'];
                    if (in_array($pos, $positions, true)) {
                        $byRank[$pos][] = $item;
                    }
                }
                ksort($byRank);

                $allMatching = [];
                foreach ($byRank as $pos => $group) {
                    foreach ($group as $g) $allMatching[] = $g;
                }
                if (!$allMatching) continue;

                // Determine if stock/slots can accommodate all matching candidates cleanly
                $selectedWinners = [];
                $resolutionMeta = null;

                if ($effectiveSlots === null || count($allMatching) <= $effectiveSlots) {
                    // Check if any position has an exact tie ONLY if positions is a single-slot prize with cupos=1
                    $selectedWinners = $allMatching;
                } else {
                    // More eligible winners than available slots!
                    // Fill strictly higher non-tied ranks first until we hit the contested rank/group.
                    $remaining = $effectiveSlots;
                    $contestedGroup = [];
                    $contestedRank = 0;
                    $confirmedBeforeTie = [];
                    foreach ($byRank as $pos => $group) {
                        if ($remaining <= 0) break;
                        if (count($group) <= $remaining) {
                            foreach ($group as $g) $confirmedBeforeTie[] = $g;
                            $remaining -= count($group);
                        } else {
                            $contestedGroup = $group;
                            $contestedRank = $pos;
                            break;
                        }
                    }

                    if ($effectiveSlots === 0) {
                        $conflictos[] = [
                            'tipo' => 'CONFLICTO_STOCK',
                            'id_premio' => $prizeId,
                            'premio_titulo' => (string)$prize['titulo'],
                            'mensaje' => 'No hay stock o cupos disponibles para asignar «' . $prize['titulo'] . '».',
                            'cupos_disponibles' => 0,
                            'candidatos_elegibles' => count($allMatching),
                        ];
                        continue;
                    }

                    // Check if admin provided a valid documented tie resolution
                    $res = $resolutionsByPrize[$prizeId] ?? null;
                    $validResolution = self::validateTieResolution($res, $contestedGroup, $remaining);
                    if ($validResolution === null) {
                        $conflictos[] = [
                            'tipo' => 'CONFLICTO_EMPATE',
                            'id_premio' => $prizeId,
                            'premio_titulo' => (string)$prize['titulo'],
                            'puesto_empatado' => $contestedRank,
                            'cupos_restantes' => $remaining,
                            'cupos_totales' => $effectiveSlots,
                            'mensaje' => 'Empate en el puesto #' . $contestedRank . ' para «' . $prize['titulo']
                                . '» (' . count($contestedGroup) . ' candidatos para ' . $remaining . ' cupo(s)). Requiere resolución autorizada y documentada.',
                            'candidatos_empatados' => array_map(static fn(array $c): array => [
                                'id_trabajador' => (int)$c['id_trabajador'],
                                'nombre_completo' => (string)($c['nombre_completo'] ?? ''),
                                'codigo_trabajador' => $c['codigo_trabajador'] ?? null,
                                'puesto' => (int)$c['puesto_efectivo'],
                                'porcentaje_cumplimiento' => (float)$c['porcentaje_cumplimiento'],
                                'puntos_kpi_periodo' => (int)$c['puntos_kpi_periodo'],
                            ], $contestedGroup),
                        ];
                        continue;
                    }
                    $selectedWinners = array_merge($confirmedBeforeTie, $validResolution['winners']);
                    $resolutionMeta = $validResolution['meta'];
                }

                foreach ($selectedWinners as $win) {
                    $pos = (int)$win['puesto_efectivo'];
                    $scopeLabel = $scope === 'GRUPO' ? 'de su grupo' : 'del ranking general';
                    $candidatos[] = [
                        'evento_clave' => "cierre:{$month}:premio:{$prizeId}:trab:{$win['id_trabajador']}:pos:{$pos}",
                        'id_premio' => $prizeId,
                        'premio_titulo' => (string)$prize['titulo'],
                        'id_trabajador' => (int)$win['id_trabajador'],
                        'nombre_completo' => (string)($win['nombre_completo'] ?? ''),
                        'codigo_trabajador' => $win['codigo_trabajador'] ?? null,
                        'modalidad_obtencion' => 'RANKING_POSICION',
                        'alcance_ranking' => $scope,
                        'puesto_definitivo' => $pos,
                        'puntaje_definitivo' => (float)$win['porcentaje_cumplimiento'],
                        'puntos_periodo' => (int)$win['puntos_kpi_periodo'],
                        'motivo' => self::ordinalPos($pos) . ' puesto ' . $scopeLabel . ' en ' . RewardNotificationService::formatPeriodEs($month),
                        'indicaciones_entrega' => $indicaciones,
                        'es_privado' => $esPrivado,
                        'stock_ilimitado' => $stockUnlimited,
                        'premio_snapshot' => $snapshot,
                        'resolucion_empate' => $resolutionMeta,
                    ];
                }
            } elseif ($modality === 'CUMPLIMIENTO_METAS') {
                $minPct = isset($rule['min_porcentaje']) && is_numeric($rule['min_porcentaje']) ? (float)$rule['min_porcentaje'] : null;
                $minKpis = isset($rule['min_kpis_aprobados']) && is_numeric($rule['min_kpis_aprobados']) ? (int)$rule['min_kpis_aprobados'] : null;
                $minPts = isset($rule['min_puntos_periodo']) && is_numeric($rule['min_puntos_periodo']) ? (int)$rule['min_puntos_periodo'] : null;
                if ($minPct === null && $minKpis === null && $minPts === null) {
                    continue;
                }

                $qualifiers = [];
                foreach ($eligiblePool as $row) {
                    if ($minPct !== null && (float)$row['porcentaje_cumplimiento'] < $minPct) continue;
                    if ($minKpis !== null && (int)$row['kpis_aprobados'] < $minKpis) continue;
                    if ($minPts !== null && (int)$row['puntos_kpi_periodo'] < $minPts) continue;
                    $qualifiers[] = $row;
                }
                if (!$qualifiers) continue;

                usort($qualifiers, static fn(array $a, array $b): int =>
                    (float)$b['porcentaje_cumplimiento'] <=> (float)$a['porcentaje_cumplimiento']
                );

                $selectedWinners = [];
                $resolutionMeta = null;
                if ($effectiveSlots === null || count($qualifiers) <= $effectiveSlots) {
                    $selectedWinners = $qualifiers;
                } else {
                    if ($effectiveSlots === 0) {
                        $conflictos[] = [
                            'tipo' => 'CONFLICTO_STOCK',
                            'id_premio' => $prizeId,
                            'premio_titulo' => (string)$prize['titulo'],
                            'mensaje' => 'No hay stock o cupos disponibles para «' . $prize['titulo'] . '».',
                            'cupos_disponibles' => 0,
                            'candidatos_elegibles' => count($qualifiers),
                        ];
                        continue;
                    }
                    // Group qualifiers by identical score tuple so ties are never broken arbitrarily
                    $scoreGroups = [];
                    foreach ($qualifiers as $q) {
                        $sKey = number_format((float)$q['porcentaje_cumplimiento'], 2, '.', '');
                        $scoreGroups[$sKey][] = $q;
                    }
                    $remaining = $effectiveSlots;
                    $confirmed = [];
                    $contested = [];
                    foreach ($scoreGroups as $grp) {
                        if ($remaining <= 0) break;
                        if (count($grp) <= $remaining) {
                            foreach ($grp as $g) $confirmed[] = $g;
                            $remaining -= count($grp);
                        } else {
                            $contested = $grp;
                            break;
                        }
                    }
                    if (!$contested) {
                        $selectedWinners = $confirmed;
                    } else {
                        $res = $resolutionsByPrize[$prizeId] ?? null;
                        $validRes = self::validateTieResolution($res, $contested, $remaining);
                        if ($validRes === null) {
                            $conflictos[] = [
                                'tipo' => 'CONFLICTO_EMPATE',
                                'id_premio' => $prizeId,
                                'premio_titulo' => (string)$prize['titulo'],
                                'puesto_empatado' => null,
                                'cupos_restantes' => $remaining,
                                'cupos_totales' => $effectiveSlots,
                                'mensaje' => 'Hay ' . count($contested) . ' colaboradores empatados que cumplen la meta de «'
                                    . $prize['titulo'] . '» para ' . $remaining . ' cupo(s). Requiere resolución documentada.',
                                'candidatos_empatados' => array_map(static fn(array $c): array => [
                                    'id_trabajador' => (int)$c['id_trabajador'],
                                    'nombre_completo' => (string)($c['nombre_completo'] ?? ''),
                                    'codigo_trabajador' => $c['codigo_trabajador'] ?? null,
                                    'porcentaje_cumplimiento' => (float)$c['porcentaje_cumplimiento'],
                                    'puntos_kpi_periodo' => (int)$c['puntos_kpi_periodo'],
                                ], $contested),
                            ];
                            continue;
                        }
                        $selectedWinners = array_merge($confirmed, $validRes['winners']);
                        $resolutionMeta = $validRes['meta'];
                    }
                }

                $criteriaParts = [];
                if ($minPct !== null) $criteriaParts[] = '≥ ' . rtrim(rtrim(number_format($minPct, 2, '.', ''), '0'), '.') . '% cumplimiento';
                if ($minKpis !== null) $criteriaParts[] = '≥ ' . $minKpis . ' KPI aprobados';
                if ($minPts !== null) $criteriaParts[] = '≥ ' . $minPts . ' pts';
                $criteriaLabel = implode(' · ', $criteriaParts);

                foreach ($selectedWinners as $win) {
                    $candidatos[] = [
                        'evento_clave' => "cierre:{$month}:premio:{$prizeId}:trab:{$win['id_trabajador']}:meta",
                        'id_premio' => $prizeId,
                        'premio_titulo' => (string)$prize['titulo'],
                        'id_trabajador' => (int)$win['id_trabajador'],
                        'nombre_completo' => (string)($win['nombre_completo'] ?? ''),
                        'codigo_trabajador' => $win['codigo_trabajador'] ?? null,
                        'modalidad_obtencion' => 'CUMPLIMIENTO_METAS',
                        'alcance_ranking' => null,
                        'puesto_definitivo' => null, // Never show a ranking position for goal-based recognitions
                        'puntaje_definitivo' => (float)$win['porcentaje_cumplimiento'],
                        'puntos_periodo' => (int)$win['puntos_kpi_periodo'],
                        'motivo' => 'Cumplimiento de metas (' . $criteriaLabel . ') en ' . RewardNotificationService::formatPeriodEs($month),
                        'indicaciones_entrega' => $indicaciones,
                        'es_privado' => $esPrivado,
                        'stock_ilimitado' => $stockUnlimited,
                        'premio_snapshot' => $snapshot,
                        'resolucion_empate' => $resolutionMeta,
                    ];
                }
            }
        }

        return [
            'candidatos' => $candidatos,
            'conflictos' => $conflictos,
        ];
    }

    public static function buildPrizeSnapshot(array $prize, array $rule, string $month): array
    {
        return [
            'id_premio' => (int)$prize['id_premio'],
            'titulo' => (string)$prize['titulo'],
            'descripcion' => (string)($prize['descripcion'] ?? ''),
            'id_imagen' => !empty($prize['id_imagen']) ? (int)$prize['id_imagen'] : null,
            'modalidad_obtencion' => (string)($prize['modalidad_obtencion'] ?? 'CANJE_PUNTOS'),
            'destino_tipo' => (string)($prize['destino_tipo'] ?? 'GENERAL'),
            'periodo_clave' => $prize['periodo_clave'] ?? $month,
            'puntos_requeridos' => (int)($prize['puntos_requeridos'] ?? 0),
            'regla_premiacion' => $rule,
            'indicaciones_entrega' => $prize['indicaciones_entrega'] ?? null,
            'capturado_en' => date('Y-m-d H:i:s'),
        ];
    }

    public static function matchesRecipients(string $destType, array $destIds, array $workerMeta, int $workerId): bool
    {
        if ($destType === 'GENERAL') return true;
        if (!$destIds) return false;
        return match ($destType) {
            'CARGOS' => in_array((int)($workerMeta['id_cargo'] ?? 0), $destIds, true),
            'AGENCIAS' => in_array((int)($workerMeta['id_agencia'] ?? 0), $destIds, true),
            'PERSONAS' => in_array($workerId, $destIds, true),
            default => false,
        };
    }

    private static function validateTieResolution(?array $res, array $contestedGroup, int $remainingSlots): ?array
    {
        if (!is_array($res)) return null;
        $justification = trim((string)($res['justificacion'] ?? ''));
        $chosenIds = $res['ganadores_elegidos'] ?? null;
        if (mb_strlen($justification) < 10 || !is_array($chosenIds) || !$chosenIds) {
            return null;
        }
        $chosenIds = array_values(array_unique(array_map('intval', $chosenIds)));
        if (count($chosenIds) > $remainingSlots) return null;

        $byId = [];
        foreach ($contestedGroup as $c) {
            $byId[(int)$c['id_trabajador']] = $c;
        }
        $winners = [];
        foreach ($chosenIds as $cid) {
            if (!isset($byId[$cid])) return null;
            $winners[] = $byId[$cid];
        }
        return [
            'winners' => $winners,
            'meta' => [
                'justificacion' => $justification,
                'ganadores_elegidos' => $chosenIds,
                'resuelto_en' => date('Y-m-d H:i:s'),
            ],
        ];
    }

    private static function collectEvaluations(PDO $db, PDO $attendance, string $month, bool $forUpdate): array
    {
        $start = $month . '-01 00:00:00';
        $end = date('Y-m-d 00:00:00', strtotime($start . ' +1 month'));
        $adminWorkers = self::fetchAdminWorkerIds($attendance);

        $unrevStmt = $db->prepare(
            'SELECT COUNT(*) FROM wp_kpi_formularios_detalle f
             WHERE f.creado_en >= ? AND f.creado_en < ? AND f.id_cargo <> 1
               AND NOT EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l WHERE l.id_detalle = f.id_detalle)'
        );
        $unrevStmt->execute([$start, $end]);
        $unreviewed = (int)$unrevStmt->fetchColumn();

        $lockSql = $forUpdate ? ' FOR UPDATE' : '';
        $rows = $db->prepare(
            'SELECT e.id_evaluacion, e.id_trabajador, e.estado, e.porcentaje_cumplimiento,
                    e.puntos_otorgados, e.peso_snapshot, e.fecha_calificacion,
                    e.fecha_limite, e.periodo_tipo,
                    v.sources_ok, v.cargo_del_reporte
             FROM wp_kpi_evaluaciones e
             JOIN (
                 SELECT l.id_evaluacion,
                        MIN(l.payload_sha256 = f.payload_sha256) AS sources_ok,
                        MIN(f.id_cargo) AS cargo_del_reporte
                 FROM wp_kpi_reporte_evaluaciones l
                 JOIN wp_kpi_formularios_detalle f ON f.id_detalle = l.id_detalle
                 GROUP BY l.id_evaluacion
             ) v ON v.id_evaluacion = e.id_evaluacion
             WHERE e.fecha_limite >= ? AND e.fecha_limite < ?
             ORDER BY e.id_trabajador, e.id_evaluacion' . $lockSql
        );
        $rows->execute([$start, $end]);
        $evaluations = $rows->fetchAll(PDO::FETCH_ASSOC);

        $persons = [];
        $approvedCount = 0;
        $observedCount = 0;
        $pendingOrTampered = 0;

        foreach ($evaluations as $e) {
            $wid = (int)$e['id_trabajador'];
            // Gerencia/Administrador conserva su evaluación personal, pero nunca compite en el ranking.
            if ((int)$e['cargo_del_reporte'] === 1 || !empty($adminWorkers[$wid])) {
                continue;
            }
            if ($e['estado'] === 'Observado') {
                $observedCount++;
                continue;
            }
            if (
                $e['estado'] !== 'Aprobado'
                || $e['porcentaje_cumplimiento'] === null
                || $e['puntos_otorgados'] === null
                || $e['fecha_calificacion'] === null
                || !(int)$e['sources_ok']
                || (float)$e['peso_snapshot'] <= 0
            ) {
                $pendingOrTampered++;
                continue;
            }
            $approvedCount++;
            $persons[$wid] ??= ['points' => 0, 'evaluations' => []];
            $persons[$wid]['points'] += (int)$e['puntos_otorgados'];
            $persons[$wid]['evaluations'][] = $e;
        }

        $rank = [];
        foreach ($persons as $wid => $v) {
            $periods = array_unique(array_column($v['evaluations'], 'periodo_tipo'));
            $period = count($periods) === 1 ? (string)reset($periods) : 'MIXTO';
            [$windowStart, $windowEnd] = MonthlyRankingScore::window($month, $period);
            if ($period === 'MIXTO') {
                [$weekStart] = MonthlyRankingScore::window($month, 'SEMANAL');
                $windowStart = min($windowStart, $weekStart);
            }
            $windowStart = max($windowStart, \WebSitePlus\Kpi\KpiOfficialScore::LAUNCH_DATE);
            if ($windowStart > $windowEnd) continue;
            try {
                $coverage = KpiLaborCalendar::periodCoverage((int)$wid, $windowStart, $windowEnd);
            } catch (\Throwable $error) {
                $pendingOrTampered++;
                continue;
            }
            if (!$coverage['tipo_historico_confirmado'] || $coverage['incidencias'] > 0) {
                $pendingOrTampered++;
                continue;
            }
            $score = MonthlyRankingScore::calculate($v['evaluations'], $coverage);
            if ($score['porcentaje'] === null) continue;
            $rank[] = [
                'id_trabajador' => (int)$wid,
                'porcentaje_cumplimiento' => $score['porcentaje'],
                'puntos_kpi_periodo' => (int)$v['points'],
                'kpis_asignados' => $score['dias_exigibles'],
                'kpis_aprobados' => $score['dias_aprobados'],
            ];
        }

        // Raw point totals are frequency-dependent (daily versus weekly forms).
        // Equal approved percentages therefore share the exact same rank.
        usort($rank, static fn(array $a, array $b): int =>
            $b['porcentaje_cumplimiento'] <=> $a['porcentaje_cumplimiento']
        );

        $previous = null;
        $position = 0;
        foreach ($rank as $index => &$r) {
            $key = number_format($r['porcentaje_cumplimiento'], 2, '.', '');
            if ($key !== $previous) {
                $position = $index + 1;
                $previous = $key;
            }
            $r['puesto'] = $position;
        }
        unset($r);

        return [
            'ranking' => $rank,
            'raw_evaluations' => $evaluations,
            'total_evaluations' => count($evaluations),
            'approved_count' => $approvedCount,
            'observed_count' => $observedCount,
            'pending_or_tampered' => $pendingOrTampered,
            'unreviewed_reports' => $unreviewed,
        ];
    }

    private static function fetchPeriodPrizes(PDO $db, string $month, bool $forUpdate): array
    {
        $lock = $forUpdate ? ' FOR UPDATE' : '';
        $st = $db->prepare(
            'SELECT id_premio, titulo, descripcion, id_imagen, puntos_requeridos,
                    stock_disponible, stock_ilimitado, estado_publicacion, modalidad_obtencion,
                    destino_tipo, destinatarios_json, regla_premiacion_json,
                    periodo_tipo, periodo_clave, cupos_premiacion, indicaciones_entrega, es_privado
             FROM wp_premios
             WHERE eliminado_en IS NULL
               AND estado_publicacion = "PUBLICADO"
               AND modalidad_obtencion IN ("RANKING_POSICION", "CUMPLIMIENTO_METAS")
               AND periodo_clave = ?
             ORDER BY id_premio ASC' . $lock
        );
        $st->execute([$month]);
        return $st->fetchAll(PDO::FETCH_ASSOC);
    }

    private static function fetchClosedRecord(PDO $db, string $month): ?array
    {
        $st = $db->prepare('SELECT * FROM wp_ranking_cierres WHERE periodo_clave = ? LIMIT 1');
        $st->execute([$month]);
        $row = $st->fetch(PDO::FETCH_ASSOC);
        return $row ?: null;
    }

    private static function fetchPolicy(PDO $db, string $month): ?array
    {
        $st = $db->prepare('SELECT * FROM wp_ranking_politicas WHERE periodo_clave = ? LIMIT 1');
        $st->execute([$month]);
        $row = $st->fetch(PDO::FETCH_ASSOC);
        return $row ?: null;
    }

    public static function fetchWorkersMetadata(PDO $attendance): array
    {
        $rows = $attendance->query(
            'SELECT t.id_trabajador, CONCAT(t.nombres, " ", t.apellidos) AS nombre_completo,
                    t.codigo_trabajador, t.foto_perfil, t.estado, t.tipo,
                    t.id_cargo, c.nombre AS cargo_nombre,
                    t.id_agencia, a.nombre AS agencia_nombre
             FROM trabajadores t
             LEFT JOIN cargos c ON c.id_cargo = t.id_cargo
             LEFT JOIN agencias a ON a.id_agencia = t.id_agencia'
        )->fetchAll(PDO::FETCH_ASSOC);
        $map = [];
        foreach ($rows as $row) {
            $map[(int)$row['id_trabajador']] = $row;
        }
        return $map;
    }

    public static function fetchAdminWorkerIds(PDO $attendance): array
    {
        $rows = $attendance->query(
            'SELECT DISTINCT t.id_trabajador
             FROM trabajadores t
             LEFT JOIN usuarios u ON u.id_trabajador = t.id_trabajador
             WHERE t.id_cargo = 1 OR u.id_rol = 1'
        )->fetchAll(PDO::FETCH_COLUMN);
        $map = [];
        foreach ($rows as $id) {
            if ((int)$id > 0) $map[(int)$id] = true;
        }
        return $map;
    }

    private static function decodeJsonObj(?string $raw): array
    {
        if ($raw === null || trim($raw) === '') return [];
        $decoded = json_decode($raw, true);
        return is_array($decoded) ? $decoded : [];
    }

    private static function ordinalPos(int $pos): string
    {
        return match ($pos) {
            1 => 'Primer',
            2 => 'Segundo',
            3 => 'Tercer',
            default => 'Puesto #' . $pos,
        };
    }
}
