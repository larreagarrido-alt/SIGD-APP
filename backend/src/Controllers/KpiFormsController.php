<?php
declare(strict_types=1);
namespace WebSitePlus\Controllers;

use PDO;
use WebSitePlus\Auth\Authorization;
use WebSitePlus\Auth\RateLimiter;
use WebSitePlus\Auth\LaborPolicy;
use WebSitePlus\Auth\KpiLaborCalendar;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\HttpException;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;
use WebSitePlus\Kpi\KpiFormCompletion;
use WebSitePlus\Kpi\KpiOfficialGoals;
use WebSitePlus\Kpi\KpiOfficialScore;
use WebSitePlus\Push\FcmPushService;

/** Preserves raw form reports. Official KPI evaluations remain a separate workflow. */
final class KpiFormsController
{
    private const TYPES = ['VENTAS','DISENADOR','DISENADOR_JUNIOR','DISENADOR_SENIOR',
        'GERENCIA','PROGRAMACION','ADMINISTRACION','ASISTENCIA_ADMIN','CONTABILIDAD',
        'COMMUNITY','COMMUNITY_MANAGER','FOTOGRAFIA','TRAFFICKER','VIDEO'];

    /** Confirms the current worker's account password before sealing a KPI on a device without biometrics. */
    public function confirmPassword(Request $request, array $session): void
    {
        $worker = (int)($session['id_trabajador'] ?? 0);
        $user = (int)($session['id_usuario'] ?? 0);
        if ($worker <= 0 || $user <= 0) Response::error('Cuenta no vinculada',403,'FORBIDDEN');
        Authorization::require($session,'kpi.entregar',$worker);
        $password = $request->input('password');
        if (!is_string($password) || $password === '' || strlen($password) > 1024)
            Response::error('Escribe la contraseña de tu cuenta',422,'VALIDATION_FAILED');
        $stmt = Database::getAttendanceConnection()->prepare('SELECT u.username,u.password
            FROM usuarios u JOIN trabajadores t ON t.id_trabajador=u.id_trabajador
            WHERE u.id_usuario=? AND u.id_trabajador=? AND t.estado="Activo" LIMIT 1');
        $stmt->execute([$user,$worker]);
        $account = $stmt->fetch(PDO::FETCH_ASSOC);
        $username = (string)($account['username'] ?? $session['username'] ?? '');
        $ip = $request->getIp();
        if ($username === '' || !RateLimiter::checkLoginAttempts($username,$ip))
            Response::error('Demasiados intentos. Vuelve a intentarlo más tarde',429,'TOO_MANY_ATTEMPTS');
        if (!$account || !password_verify($password,(string)$account['password'])) {
            RateLimiter::recordAttempt($username,$ip,false,'KPI_PASSWORD_INVALID');
            Response::error('Contraseña incorrecta',403,'INVALID_CREDENTIALS');
        }
        Response::success(['verified'=>true,'id_trabajador'=>$worker]);
    }

    /** Only mappings approved for the authenticated worker's current labor cargo. */
    public function allowed(Request $request, array $session): void
    {
        $worker = (int) ($session['id_trabajador'] ?? 0);
        if ($worker <= 0) Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        Authorization::require($session, 'kpi.ver', $worker);
        Authorization::require($session, 'kpi.entregar', $worker);
        $attendance = Database::getAttendanceConnection()->prepare(
            'SELECT t.id_cargo,t.tipo,c.nombre AS cargo_nombre FROM trabajadores t JOIN cargos c ON c.id_cargo=t.id_cargo WHERE t.id_trabajador=? AND t.estado="Activo"');
        $attendance->execute([$worker]);
        $labor = $attendance->fetch(PDO::FETCH_ASSOC);
        $cargo = (int) ($labor['id_cargo'] ?? 0);
        if ($cargo <= 0) Response::error('Cargo activo no disponible', 403, 'FORBIDDEN');
        $st = Database::getConnection()->prepare(
            'SELECT tipo_formulario FROM wp_kpi_formulario_cargos WHERE id_cargo=? AND aprobado_en IS NOT NULL ORDER BY tipo_formulario');
        $st->execute([$cargo]);
        $types = array_values(array_intersect($st->fetchAll(PDO::FETCH_COLUMN), self::TYPES));
        // The current labor cargo is the assignment source; no administrator enters worker IDs.
        if ($types) self::syncApprovedAssignment($worker,$cargo,$types);
        $leave = LaborPolicy::approvedLeaveOnDate($worker, date('Y-m-d'));
        $calendar=KpiLaborCalendar::currentWeek($worker);
        foreach ($calendar['dias'] as &$day) {
            if ((string)$day['fecha'] >= KpiOfficialScore::LAUNCH_DATE) continue;
            $day['manana']=false;
            $day['tarde']=false;
            $day['turnos_exigibles']=0;
            $day['estado']='NO_EXIGIBLE';
            $day['motivo']='Antes del inicio oficial de KPI';
        }
        unset($day);
        $completed=[];
        $completedTypes=[];
        $weekStart=(string)$calendar['semana_desde'];
        $weekEnd=(new \DateTimeImmutable($weekStart))->modify('+7 days')->format('Y-m-d');
        $reports=Database::getConnection()->prepare('SELECT tipo_formulario,payload_json FROM wp_kpi_formularios_detalle WHERE id_trabajador=? AND actualizado_en>=? ORDER BY id_detalle DESC LIMIT 200');
        $reports->execute([$worker,$calendar['semana_desde']]);
        foreach ($reports as $report) {
            if (!in_array($report['tipo_formulario'],$types,true)) continue;
            $payload=json_decode((string)$report['payload_json'],true);
            if (is_array($payload)) {
                $units=KpiFormCompletion::units((string)$report['tipo_formulario'],$payload);
                $completed+=$units;
                foreach (array_keys($units) as $unit) {
                    $date=substr($unit,0,10);
                    if ($date >= $weekStart && $date < $weekEnd) {
                        $completedTypes[(string)$report['tipo_formulario']]=true;
                        break;
                    }
                }
            }
        }
        $nextDue=null;
        $today=date('Y-m-d');
        $pendingToday=['manana'=>false,'tarde'=>false];
        foreach ($calendar['dias'] as $day) {
            $date=(string)$day['fecha'];
            if (!empty($day['permiso_aprobado'])
                || !empty($completed[$date.':DIA'])) continue;
            if ($date===$today) {
                $pendingToday['manana']=!empty($day['manana']) && empty($completed[$date.':MANANA']);
                $pendingToday['tarde']=!empty($day['tarde']) && empty($completed[$date.':TARDE']);
            }
            $missingMorning=!empty($day['manana']) && empty($completed[$date.':MANANA']);
            $missingAfternoon=!empty($day['tarde']) && empty($completed[$date.':TARDE']);
            if ($nextDue===null && ($missingMorning || $missingAfternoon)) {
                $nextDue=$date;
            }
        }
        Response::success(['id_trabajador'=>$worker,'id_cargo'=>$cargo,
            'cargo_nombre'=>(string)$labor['cargo_nombre'],'tipo_trabajador'=>(string)$labor['tipo'],
            'tipos_formulario'=>$types,
            'tipos_con_entrega_semana'=>array_keys($completedTypes),
            'proxima_entrega_kpi'=>$types ? $nextDue : null,
            'turnos_kpi_pendientes_hoy'=>$types ? $pendingToday : ['manana'=>false,'tarde'=>false],
            'calendario_laboral'=>$calendar,
            'turnos_kpi_entregados'=>$types ? KpiFormCompletion::delivered($calendar,$completed,date('Y-m-d')) : 0,
            'turnos_kpi_pendientes'=>$types ? KpiFormCompletion::pending($calendar,$completed,date('Y-m-d')) : 0,
            'ausencia_aprobada'=>$leave ? [
                'tipo'=>(string)$leave['tipo_permiso'],
                'fecha_inicio'=>(string)$leave['fecha_inicio'],
                'fecha_fin'=>(string)$leave['fecha_fin'],
            ] : null]);
    }

    private static function syncApprovedAssignment(int $worker, int $cargo, array $types): void
    {
        $db=Database::getConnection();
        $find=$db->prepare('SELECT id_kpi FROM wp_kpi_definiciones WHERE id_cargo_objetivo=?
            AND codigo=? AND tipo_metrica="PORCENTAJE" AND unidad_medida="CUMPLIMIENTO"
            AND activo=1 AND regla_aprobada_en IS NOT NULL LIMIT 1');
        $exists=$db->prepare('SELECT 1 FROM wp_kpi_asignaciones WHERE id_trabajador=? AND id_kpi=?
            AND activo=1 AND fecha_inicio<=CURDATE() AND (fecha_fin IS NULL OR fecha_fin>=CURDATE()) LIMIT 1');
        $insert=$db->prepare('INSERT IGNORE INTO wp_kpi_asignaciones
            (id_trabajador,id_kpi,fecha_inicio,asignado_por) VALUES (?,?,CURDATE(),NULL)');
        foreach ($types as $type) {
            $find->execute([$cargo,'SIGD-OFICIAL-CARGO-'.$cargo]);
            $kpi=(int)$find->fetchColumn();
            if (!$kpi) continue;
            $exists->execute([$worker,$kpi]);
            if (!$exists->fetchColumn()) $insert->execute([$worker,$kpi]);
        }
    }

    public function sync(Request $request, array $session): void
    {
        $worker = (int) ($session['id_trabajador'] ?? 0);
        if ($worker <= 0) Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        Authorization::require($session, 'kpi.entregar', $worker);
        $attendance = Database::getAttendanceConnection()->prepare('SELECT id_cargo,nombres,apellidos FROM trabajadores WHERE id_trabajador=? AND estado="Activo"');
        $attendance->execute([$worker]);
        $labor = $attendance->fetch(PDO::FETCH_ASSOC);
        $cargo = (int) ($labor['id_cargo'] ?? 0);
        if ($cargo <= 0) Response::error('Cargo activo no disponible', 403, 'FORBIDDEN');
        $workerName = trim((string)($labor['nombres'] ?? '').' '.(string)($labor['apellidos'] ?? ''));
        if ($workerName === '') $workerName = 'Trabajador #'.$worker;
        $receivedAt = date('d/m/Y H:i');
        $records = $request->getBody()['records'] ?? null;
        if (!is_array($records) || !array_is_list($records) || count($records) < 1 || count($records) > 20) {
            Response::error('Se requieren entre 1 y 20 reportes', 422, 'VALIDATION_FAILED');
        }
        $rows = [];
        foreach ($records as $record) {
            if (!is_array($record)) Response::error('Reporte inválido', 422, 'VALIDATION_FAILED');
            $type = $record['tipo_formulario'] ?? null;
            $uid = $record['registro_uid'] ?? null;
            $revision = $record['revision'] ?? null;
            $payload = $record['payload'] ?? null;
            if (!is_string($type) || !in_array($type, self::TYPES, true)
                || !is_string($uid) || preg_match('/^[A-Za-z0-9_.:-]{1,100}$/D', $uid) !== 1
                || !is_int($revision) || $revision < 1
                || !is_array($payload) || array_is_list($payload)) {
                Response::error('Tipo, identidad, revisión o contenido inválido', 422, 'VALIDATION_FAILED');
            }
            if ($type==='PROGRAMACION' && !KpiFormCompletion::units($type,$payload))
                Response::error('La ficha de Programación necesita fecha y turno válidos',422,'FORM_SHIFT_REQUIRED');
            $json = json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
            if ($json === false || strlen($json) > 262144) Response::error('Reporte demasiado grande', 422, 'VALIDATION_FAILED');
            $key = $type . ':' . $uid;
            if (isset($rows[$key])) Response::error('Reporte repetido en lote', 422, 'VALIDATION_FAILED');
            $rows[$key] = compact('type','uid','revision','json') + ['hash' => hash('sha256', $json)];
        }
        $newNoticeIds = [];
        $accepted = Database::transaction(function (PDO $db) use ($rows, $worker, $cargo, $session, $workerName, $receivedAt, &$newNoticeIds): array {
            $metaRevision=(int)$db->query('SELECT revision FROM wp_kpi_plantillas_estado WHERE id=1 FOR UPDATE')->fetchColumn();
            $mapping = $db->prepare('SELECT 1 FROM wp_kpi_formulario_cargos WHERE id_cargo=? AND tipo_formulario=? AND aprobado_en IS NOT NULL');
            $select = $db->prepare('SELECT id_detalle,id_cargo,revision,payload_sha256,payload_json FROM wp_kpi_formularios_detalle WHERE id_trabajador=? AND tipo_formulario=? AND registro_uid=? FOR UPDATE');
            $insert = $db->prepare('INSERT INTO wp_kpi_formularios_detalle (id_trabajador,id_usuario,id_cargo,tipo_formulario,registro_uid,revision,meta_revision,payload_json,payload_sha256) VALUES (?,?,?,?,?,?,?,?,?)');
            $update = $db->prepare('UPDATE wp_kpi_formularios_detalle SET id_usuario=?,id_cargo=?,revision=?,meta_revision=?,payload_json=?,payload_sha256=? WHERE id_trabajador=? AND tipo_formulario=? AND registro_uid=? AND revision<?');
            $reviewers = Database::getAttendanceConnection()->query('SELECT u.id_usuario,u.id_rol,u.id_trabajador,t.id_agencia
                FROM usuarios u JOIN trabajadores t ON t.id_trabajador=u.id_trabajador
                WHERE t.estado="Activo" AND u.id_trabajador IS NOT NULL AND u.id_trabajador>0');
            $reviewerWorkers = [];
            foreach ($reviewers->fetchAll(PDO::FETCH_ASSOC) as $reviewer) {
                if ((int)$reviewer['id_trabajador'] !== $worker
                    && Authorization::allows($reviewer,'kpi.revisar',$worker)) {
                    $reviewerWorkers[(int)$reviewer['id_trabajador']] = true;
                }
            }
            $notify = $db->prepare('INSERT INTO wp_notificaciones (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id) VALUES (?,\'AVISO_GENERAL\',\'Formulario KPI recibido\',?,\'kpi_formulario\',?)');
            $confirmWorker = $db->prepare('INSERT INTO wp_notificaciones (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id) VALUES (?,\'AVISO_GENERAL\',\'Formulario KPI enviado\',\'Tu formulario KPI fue recibido correctamente. Queda pendiente de revisión.\',\'kpi_formulario\',?)');
            $ids = [];
            foreach ($rows as $key => $row) {
                $mapping->execute([$cargo,$row['type']]);
                if (!$mapping->fetchColumn()) throw new HttpException('Formulario sin correspondencia de cargo aprobada', 422, 'FORM_NOT_ASSIGNED');
                $select->execute([$worker,$row['type'],$row['uid']]);
                $old = $select->fetch();
                $changed = false;
                if ($old) {
                    if ((int)$old['id_cargo'] !== $cargo)
                        throw new HttpException('El reporte pertenece a un cargo anterior', 409, 'CARGO_CHANGED');
                    if ((int) $old['revision'] > $row['revision']) throw new HttpException('Revisión anterior', 409, 'STALE_REPORT');
                    if ((int) $old['revision'] === $row['revision']) {
                        if (!hash_equals((string) $old['payload_sha256'], $row['hash'])) throw new HttpException('Revisión con distinto contenido', 409, 'REPORT_CONFLICT');
                    } else {
                        $update->execute([(int)$session['id_usuario'],$cargo,$row['revision'],$metaRevision,$row['json'],$row['hash'],$worker,$row['type'],$row['uid'],$row['revision']]);
                        if ($update->rowCount() !== 1) throw new HttpException('Revisión concurrente', 409, 'REPORT_CONFLICT');
                        $changed = true;
                    }
                } else {
                    $insert->execute([$worker,(int)$session['id_usuario'],$cargo,$row['type'],$row['uid'],$row['revision'],$metaRevision,$row['json'],$row['hash']]);
                    $changed = true;
                }
                $oldPayload=$old?json_decode((string)$old['payload_json'],true):[];
                $newPayload=json_decode($row['json'],true);
                $before=KpiFormCompletion::units($row['type'],is_array($oldPayload)?$oldPayload:[]);
                $after=KpiFormCompletion::units($row['type'],is_array($newPayload)?$newPayload:[]);
                $newUnits=array_diff_key($after,$before);
                if ($changed && $newUnits) {
                    $reportId = $old ? (int)$old['id_detalle'] : (int)$db->lastInsertId();
                    $confirmWorker->execute([$worker,$reportId]);
                    $newNoticeIds[] = (int)$db->lastInsertId();
                    foreach (array_keys($reviewerWorkers) as $adminWorker) {
                        foreach (array_keys($newUnits) as $unit) {
                            $notify->execute([$adminWorker, $workerName.': KPI de '.$row['type'].' del '.$unit.' recibido el '.$receivedAt.' (hora de Lima).', $reportId]);
                            $newNoticeIds[] = (int)$db->lastInsertId();
                        }
                    }
                }
                $ids[] = ['tipo_formulario'=>$row['type'],'registro_uid'=>$row['uid'],'revision'=>$row['revision'],'payload_sha256'=>$row['hash']];
            }
            return $ids;
        });
        if ($newNoticeIds) {
            try { FcmPushService::dispatchIds($newNoticeIds); }
            catch (\Throwable $e) { error_log('SIGD FCM dispatch unavailable after KPI save'); }
        }
        Response::success(['id_trabajador'=>$worker,'accepted'=>$accepted], 'Reportes confirmados');
    }

    public function list(Request $request, array $session): void
    {
        $worker = (int) ($request->getQuery('id_trabajador', $session['id_trabajador'] ?? 0));
        if ($worker <= 0) Response::error('Trabajador inválido', 422, 'VALIDATION_FAILED');
        Authorization::require($session, 'kpi.ver', $worker);
        $type = $request->getQuery('tipo_formulario', '');
        if (!is_string($type) || ($type !== '' && !in_array($type, self::TYPES, true))) Response::error('Formulario inválido', 422, 'VALIDATION_FAILED');
        $uid = $request->getQuery('registro_uid', '');
        if (!is_string($uid) || ($uid !== '' && preg_match('/^[A-Za-z0-9_.:-]{1,100}$/D', $uid)!==1))
            Response::error('Identidad de reporte inválida', 422, 'VALIDATION_FAILED');
        $after = filter_var($request->getQuery('after_id', 0), FILTER_VALIDATE_INT);
        $limit = filter_var($request->getQuery('limit', 100), FILTER_VALIDATE_INT);
        if ($after === false || $after < 0 || $limit === false || $limit < 1 || $limit > 100) {
            Response::error('Paginación inválida', 422, 'VALIDATION_FAILED');
        }
        $sql = 'SELECT id_detalle,id_cargo,tipo_formulario,registro_uid,revision,meta_revision,payload_json,payload_sha256,actualizado_en FROM wp_kpi_formularios_detalle WHERE id_trabajador=?';
        $args = [$worker];
        if ($type !== '') { $sql .= ' AND tipo_formulario=?'; $args[] = $type; }
        if ($uid !== '') { $sql .= ' AND registro_uid=?'; $args[] = $uid; }
        $count = Database::getConnection()->prepare('SELECT COUNT(*) FROM wp_kpi_formularios_detalle WHERE id_trabajador=?'
            . ($type !== '' ? ' AND tipo_formulario=?' : '') . ($uid !== '' ? ' AND registro_uid=?' : ''));
        $count->execute($args);
        $total = (int) $count->fetchColumn();
        $sql .= ' AND id_detalle > ' . (int) $after . ' ORDER BY id_detalle ASC LIMIT ' . (int) $limit;
        $st = Database::getConnection()->prepare($sql);
        $st->execute($args);
        $items = [];
        foreach ($st as $row) {
            $row['payload'] = json_decode($row['payload_json'], true);
            unset($row['payload_json']);
            if ($row['tipo_formulario'] === 'COMMUNITY_MANAGER') {
                try {
                    $row['metas_oficiales'] = KpiOfficialGoals::forReport(Database::getConnection(),
                        'COMMUNITY_MANAGER', $row['meta_revision'] === null ? null : (int)$row['meta_revision']);
                } catch (\Throwable $missingGoals) {
                    $row['metas_oficiales'] = KpiOfficialGoals::defaults('COMMUNITY_MANAGER');
                }
            }
            $items[] = $row;
        }
        $lastId = $items ? (int) $items[count($items)-1]['id_detalle'] : (int) $after;
        Response::success(['id_trabajador'=>$worker,'total'=>$total,'registros'=>$items,
            'next_after_id'=>$lastId,'has_more'=>count($items)===(int)$limit]);
    }
}
