<?php
declare(strict_types=1);

namespace WebSitePlus\Controllers;

use PDO;
use WebSitePlus\Auth\Authorization;
use WebSitePlus\Auth\KpiLaborCalendar;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;
use WebSitePlus\Kpi\KpiFormCompletion;
use WebSitePlus\Kpi\KpiOfficialScore;
use WebSitePlus\Push\FcmPushService;

/** Notifications always belong to the worker in the authenticated session. */
final class NotificationsController
{
    private static function worker(array $session): int
    {
        $worker = (int) ($session['id_trabajador'] ?? 0);
        if ($worker <= 0) Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        Authorization::require($session, 'auth.perfil', $worker);
        return $worker;
    }

    public function own(Request $request, array $session): void
    {
        $worker = self::worker($session);
        $kpiVerified = true;
        $kpiDiagnostic = null;
        try { $created = self::syncKpiDueForWorker($worker, (int)($session['id_rol'] ?? 0)); }
        catch (\Throwable $e) {
            $kpiVerified = false;
            $kpiDiagnostic = self::diagnosticCode($e);
            error_log('SIGD KPI reminder sync: '.get_class($e).' at '.basename($e->getFile()).':'.$e->getLine());
            $created = [];
        }
        if ($created) {
            try { FcmPushService::dispatchIds($created); }
            catch (\Throwable $e) { error_log('SIGD FCM dispatch unavailable after KPI reminder'); }
        }
        if ((int)($session['id_rol'] ?? 0) === 1) {
            try {
                // El administrador debe ver pendientes aunque los trabajadores no hayan abierto SIGD.
                $staffSync = self::syncKpiDueForAllActiveWorkers();
                if ($staffSync['errors'] > 0) {
                    $kpiVerified = false;
                    $kpiDiagnostic = $staffSync['first_error'];
                }
                $teamCreated = self::syncTeamKpiDueForAdmins();
                if ($teamCreated) FcmPushService::dispatchIds($teamCreated);
            } catch (\Throwable $e) {
                $kpiVerified = false;
                $kpiDiagnostic = self::diagnosticCode($e);
                error_log('SIGD team KPI reminder sync: '.get_class($e).' at '.basename($e->getFile()).':'.$e->getLine());
            }
        }
        try { $eligiblePrizes = PremiosPublicacionesController::dispatchDueForWorker($worker); }
        catch (\Throwable $e) {
            error_log('SIGD prize notice sync: '.get_class($e).' at '.basename($e->getFile()).':'.$e->getLine());
            $eligiblePrizes = [];
        }
        $db = Database::getConnection();
        try {
            $query = $db->prepare('SELECT id_notificacion, tipo, prioridad, categoria, titulo, mensaje, referencia_tipo, referencia_id, referencia_periodo, leida, creado_en FROM wp_notificaciones WHERE id_trabajador=? ORDER BY creado_en DESC, id_notificacion DESC LIMIT 100');
            $query->execute([$worker]);
            $rows = $query->fetchAll(PDO::FETCH_ASSOC);
        } catch (\Throwable $fallback) {
            $query = $db->prepare('SELECT id_notificacion, tipo, "NORMAL" AS prioridad, "GENERAL" AS categoria, titulo, mensaje, referencia_tipo, referencia_id, NULL AS referencia_periodo, leida, creado_en FROM wp_notificaciones WHERE id_trabajador=? ORDER BY creado_en DESC, id_notificacion DESC LIMIT 100');
            $query->execute([$worker]);
            $rows = $query->fetchAll(PDO::FETCH_ASSOC);
        }
        $notices = array_values(array_filter($rows,
            static fn(array $notice): bool => !in_array($notice['referencia_tipo'],
                    ['kpi_turno_resuelto', 'kpi_equipo_resuelto'], true)
                && (!(in_array($notice['referencia_tipo'], ['kpi_turno', 'kpi_equipo'], true)
                    && (int)$notice['referencia_id'] < (int)str_replace('-', '', KpiOfficialScore::LAUNCH_DATE) * 10))
                && ($notice['tipo'] !== 'PREMIO_DISPONIBLE'
                    || $notice['referencia_tipo'] !== 'premio'
                    || in_array((int)$notice['referencia_id'], $eligiblePrizes, true))));
        $pushRegistered = null;
        $deviceUid = (string)($request->getDeviceUid() ?? '');
        if (preg_match('/^[a-f0-9-]{36}$/iD', $deviceUid) === 1) {
            try {
                $status = $db->prepare('SELECT 1 FROM wp_push_dispositivos
                    WHERE id_usuario=? AND device_uid=? AND token IS NOT NULL LIMIT 1');
                $status->execute([(int)($session['id_usuario'] ?? 0), $deviceUid]);
                $pushRegistered = $status->fetchColumn() !== false;
            } catch (\Throwable $e) {
                error_log('SIGD push device check: '.get_class($e));
            }
        }
        Response::success(['id_trabajador' => $worker, 'notificaciones' => $notices,
            'recordatorios_kpi_verificados' => $kpiVerified,
            'recordatorios_kpi_diagnostico' => $kpiDiagnostic,
            'push_dispositivo_registrado' => $pushRegistered]);
    }

    private static function diagnosticCode(\Throwable $error): string
    {
        // No SQL, nombres, rutas privadas ni mensajes de excepción en la API.
        return (new \ReflectionClass($error))->getShortName()
            .'@'.basename($error->getFile()).':'.$error->getLine();
    }

    /** Refreshes only the signed-in worker's reminders from approved labor shifts. */
    public static function syncKpiDueForWorker(int $worker, int $roleId): array
    {
        if (!in_array($roleId, [5, 6], true)
            || date('Y-m-d') < KpiOfficialScore::LAUNCH_DATE) return [];
        $attendance = Database::getAttendanceConnection();
        $labor = $attendance->prepare('SELECT id_cargo FROM trabajadores WHERE id_trabajador=? AND estado="Activo"');
        $labor->execute([$worker]);
        $cargo = (int)$labor->fetchColumn();
        if ($cargo <= 0) return [];
        $db = Database::getConnection();
        $forms = $db->prepare('SELECT tipo_formulario FROM wp_kpi_formulario_cargos WHERE id_cargo=? AND aprobado_en IS NOT NULL');
        $forms->execute([$cargo]);
        $types = $forms->fetchAll(PDO::FETCH_COLUMN);
        if (!$types) return [];
        $today = date('Y-m-d');
        $weekStart = (new \DateTimeImmutable($today))->modify('monday this week');
        $lookback = $weekStart->modify('-7 days')->format('Y-m-d');
        $calendar = KpiLaborCalendar::periodCoverage($worker, $lookback, $today);
        $reports = $db->prepare('SELECT tipo_formulario,payload_json FROM wp_kpi_formularios_detalle
            WHERE id_trabajador=? AND actualizado_en>=? ORDER BY id_detalle DESC LIMIT 200');
        $reports->execute([$worker,$lookback]);
        $completed = [];
        foreach ($reports as $report) {
            $payload = json_decode((string)$report['payload_json'], true);
            if (is_array($payload)) $completed += KpiFormCompletion::units((string)$report['tipo_formulario'], $payload);
        }
        $hour = (int)date('G');
        $due = self::plannedKpiDue($calendar, $completed, $today, $hour);
        $from = (int)str_replace('-', '', $lookback) * 10;
        $afterWeek = $weekStart->modify('+7 days')->format('Ymd');
        $to = (int)$afterWeek * 10;
        $select = $db->prepare('SELECT tipo,referencia_id FROM wp_notificaciones
            WHERE id_trabajador=? AND referencia_tipo="kpi_turno" AND referencia_id>=? AND referencia_id<?');
        $select->execute([$worker,$from,$to]);
        $existing = [];
        foreach ($select as $row) $existing[$row['tipo'].':'.$row['referencia_id']] = true;
        $remove = $db->prepare('UPDATE wp_notificaciones SET referencia_tipo="kpi_turno_resuelto",
            leida=1,fecha_leida=NOW(),enviada_push=1 WHERE id_trabajador=?
            AND referencia_tipo="kpi_turno" AND referencia_id=? AND tipo=?');
        foreach (array_keys($existing) as $key) {
            if (isset($due[$key])) continue;
            [$type,$ref] = explode(':',$key,2);
            $remove->execute([$worker,(int)$ref,$type]);
        }
        $insert = $db->prepare('INSERT INTO wp_notificaciones
            (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id)
            SELECT ?,?,?,?,"kpi_turno",? FROM DUAL WHERE NOT EXISTS
            (SELECT 1 FROM wp_notificaciones WHERE id_trabajador=? AND tipo=?
             AND referencia_tipo="kpi_turno" AND referencia_id=?)');
        $created = [];
        foreach ($due as $key => $item) {
            if (isset($existing[$key])) continue;
            $insert->execute([$worker,$item['tipo'],$item['titulo'],$item['mensaje'],$item['referencia_id'],
                $worker,$item['tipo'],$item['referencia_id']]);
            if ($insert->rowCount() === 1) $created[] = (int)$db->lastInsertId();
        }
        return $created;
    }

    /** Pure decision table, shared by server tests and notification creation. */
    public static function plannedKpiDue(array $calendar, array $completed, string $today, int $hour): array
    {
        $due = [];
        foreach (($calendar['dias'] ?? []) as $day) {
            if (!is_array($day) || empty($day['fecha'])) continue;
            $date = (string)$day['fecha'];
            if ($date < KpiOfficialScore::LAUNCH_DATE || $date > $today
                || !empty($day['permiso_aprobado']) || !empty($completed[$date.':DIA'])) continue;
            foreach (['MANANA'=>['manana',1,12], 'TARDE'=>['tarde',2,17]] as $shift => [$field,$digit,$startHour]) {
                if (empty($day[$field]) || !empty($completed[$date.':'.$shift])
                    || ($date === $today && $hour < $startHour)) continue;
                // El plazo de la ficha diaria termina a las 20:00 de Lima.
                // Un turno de hoy no debe seguir figurando «por vencer» después del cierre.
                $overdue = $date < $today || ($date === $today && $hour >= 20);
                $type = $overdue ? 'KPI_VENCIDO' : 'KPI_POR_VENCER';
                $ref = (int)str_replace('-','',$date)*10+$digit;
                $label = $shift === 'MANANA' ? 'mañana' : 'tarde';
                $due[$type.':'.$ref] = ['tipo'=>$type,'referencia_id'=>$ref,
                    'titulo'=>$overdue ? 'Tu KPI está vencido' : 'Tu KPI de hoy está por vencer',
                    'mensaje'=>$overdue
                        ? 'Falta confirmar tu KPI del turno de '.$label.' del '.$date.'. Revisa Mis KPI.'
                        : 'Tu turno de '.$label.' de hoy requiere un KPI. Entra a Mis KPI para enviarlo.'];
            }
        }
        return $due;
    }

    /** Resumen para administradores de los turnos que siguen pendientes. */
    public static function syncKpiDueForAllActiveWorkers(): array
    {
        $db = Database::getConnection();
        $people = $db->query('SELECT DISTINCT u.id_trabajador,u.id_rol
            FROM usuarios u JOIN trabajadores t ON t.id_trabajador=u.id_trabajador
            JOIN wp_kpi_formulario_cargos f ON f.id_cargo=t.id_cargo AND f.aprobado_en IS NOT NULL
            LEFT JOIN wp_situacion_laboral sl ON sl.id_trabajador=t.id_trabajador
            WHERE u.id_rol IN (5,6) AND t.estado="Activo"
              AND (sl.situacion IS NULL OR sl.situacion="VIGENTE")');
        $created = [];
        $errors = 0;
        $firstError = null;
        foreach ($people->fetchAll(PDO::FETCH_ASSOC) as $person) {
            try {
                $created = array_merge($created, self::syncKpiDueForWorker(
                    (int)$person['id_trabajador'], (int)$person['id_rol']));
            } catch (\Throwable $e) {
                $errors++;
                $firstError ??= self::diagnosticCode($e);
                error_log('SIGD KPI reminder worker sync: '.get_class($e)
                    .' at '.basename($e->getFile()).':'.$e->getLine());
            }
        }
        return ['created'=>$created, 'errors'=>$errors, 'first_error'=>$firstError];
    }

    /** Resumen para administradores de los turnos que siguen pendientes. */
    public static function syncTeamKpiDueForAdmins(): array
    {
        if (date('Y-m-d') < KpiOfficialScore::LAUNCH_DATE) return [];
        $db = Database::getConnection();
        $today = date('Y-m-d');
        $since = max((int)str_replace('-', '', (new \DateTimeImmutable($today))->modify('-7 days')->format('Y-m-d')),
            (int)str_replace('-', '', KpiOfficialScore::LAUNCH_DATE)) * 10;
        $until = (int)str_replace('-', '', $today) * 10 + 3;
        $staff = $db->prepare('SELECT n.tipo,n.referencia_id,COUNT(DISTINCT n.id_trabajador) AS trabajadores
            FROM wp_notificaciones n
            JOIN trabajadores t ON t.id_trabajador=n.id_trabajador AND t.estado="Activo"
            LEFT JOIN wp_situacion_laboral sl ON sl.id_trabajador=t.id_trabajador
            WHERE n.referencia_tipo="kpi_turno"
              AND n.tipo IN ("KPI_POR_VENCER","KPI_VENCIDO")
              AND n.referencia_id>=? AND n.referencia_id<?
              AND (sl.situacion IS NULL OR sl.situacion="VIGENTE")
            GROUP BY n.tipo,n.referencia_id');
        $staff->execute([$since,$until]);
        $due = [];
        foreach ($staff->fetchAll(PDO::FETCH_ASSOC) as $row) {
            $due[$row['tipo'].':'.$row['referencia_id']] = $row;
        }
        $admins = $db->query('SELECT DISTINCT u.id_trabajador FROM usuarios u
            JOIN trabajadores t ON t.id_trabajador=u.id_trabajador
            LEFT JOIN wp_situacion_laboral sl ON sl.id_trabajador=t.id_trabajador
            WHERE u.id_rol=1 AND t.estado="Activo" AND u.id_trabajador IS NOT NULL
              AND (sl.situacion IS NULL OR sl.situacion="VIGENTE")');
        $existingQuery = $db->prepare('SELECT id_notificacion,tipo,referencia_id,mensaje FROM wp_notificaciones
            WHERE id_trabajador=? AND referencia_tipo="kpi_equipo" AND referencia_id>=? AND referencia_id<?');
        $delete = $db->prepare('UPDATE wp_notificaciones SET referencia_tipo="kpi_equipo_resuelto",
            leida=1,fecha_leida=NOW(),enviada_push=1 WHERE id_trabajador=?
            AND referencia_tipo="kpi_equipo" AND tipo=? AND referencia_id=?');
        $insert = $db->prepare('INSERT INTO wp_notificaciones
            (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id)
            SELECT ?,?,?,?,"kpi_equipo",? FROM DUAL WHERE NOT EXISTS
            (SELECT 1 FROM wp_notificaciones WHERE id_trabajador=? AND tipo=?
             AND referencia_tipo="kpi_equipo" AND referencia_id=?)');
        $update = $db->prepare('UPDATE wp_notificaciones SET mensaje=?
            WHERE id_notificacion=? AND id_trabajador=?');
        $requeue = $db->prepare('UPDATE wp_notificaciones SET mensaje=?,leida=0,
            fecha_leida=NULL,enviada_push=0 WHERE id_notificacion=? AND id_trabajador=?');
        $created = [];
        foreach ($admins->fetchAll(PDO::FETCH_COLUMN) as $admin) {
            $admin = (int)$admin;
            $existingQuery->execute([$admin,$since,$until]);
            $existing = [];
            foreach ($existingQuery->fetchAll(PDO::FETCH_ASSOC) as $row)
                $existing[$row['tipo'].':'.$row['referencia_id']] = $row;
            foreach ($existing as $key => $old) {
                if (isset($due[$key])) continue;
                [$type,$ref] = explode(':',$key,2);
                $delete->execute([$admin,$type,(int)$ref]);
            }
            foreach ($due as $key => $row) {
                $overdue = $row['tipo'] === 'KPI_VENCIDO';
                $count = (int)$row['trabajadores'];
                $date = substr((string)$row['referencia_id'],0,4).'-'.substr((string)$row['referencia_id'],4,2).'-'.substr((string)$row['referencia_id'],6,2);
                $shift = str_ends_with((string)$row['referencia_id'],'1') ? 'mañana' : 'tarde';
                $title = $overdue ? 'KPI vencidos del equipo' : 'KPI del equipo por vencer';
                $message = $count.' trabajador(es) sin ficha del turno de '.$shift.' del '.$date.'. Revisa Reportes.';
                if (isset($existing[$key])) {
                    $old = $existing[$key];
                    if ($old['mensaje'] !== $message) {
                        if ($count > (int)$old['mensaje']) {
                            $requeue->execute([$message,(int)$old['id_notificacion'],$admin]);
                            $created[] = (int)$old['id_notificacion'];
                        } else $update->execute([$message,(int)$old['id_notificacion'],$admin]);
                    }
                    continue;
                }
                $insert->execute([$admin,$row['tipo'],$title,$message,(int)$row['referencia_id'],
                    $admin,$row['tipo'],(int)$row['referencia_id']]);
                if ($insert->rowCount() === 1) $created[] = (int)$db->lastInsertId();
            }
        }
        return $created;
    }

    public function read(Request $request, array $session, int $id): void
    {
        $worker = self::worker($session);
        if ($id <= 0 || !is_bool($request->input('leida'))) {
            Response::error('Notificacion o estado invalido', 422, 'VALIDATION_FAILED');
        }
        $read = $request->input('leida');
        $db = Database::getConnection();
        $query = $db->prepare('UPDATE wp_notificaciones SET leida=?, fecha_leida=IF(?=1,NOW(),NULL) WHERE id_notificacion=? AND id_trabajador=?');
        $query->execute([$read ? 1 : 0, $read ? 1 : 0, $id, $worker]);
        $exists = $db->prepare('SELECT 1 FROM wp_notificaciones WHERE id_notificacion=? AND id_trabajador=?');
        $exists->execute([$id, $worker]);
        if (!$exists->fetchColumn()) Response::error('Notificacion no encontrada', 404, 'NOT_FOUND');
        Response::success(['id_notificacion' => $id, 'leida' => $read]);
    }

    public function readAll(Request $request, array $session): void
    {
        $worker = self::worker($session);
        $db = Database::getConnection();
        $query = $db->prepare('UPDATE wp_notificaciones SET leida=1, fecha_leida=NOW() WHERE id_trabajador=? AND leida=0');
        $query->execute([$worker]);
        Response::success(['id_trabajador' => $worker, 'actualizadas' => $query->rowCount()]);
    }
}
