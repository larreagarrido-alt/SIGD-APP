<?php
declare(strict_types=1);
namespace WebSitePlus\Controllers;

use PDO;
use WebSitePlus\Auth\AuditService;
use WebSitePlus\Auth\Authorization;
use WebSitePlus\Core\Config;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;

/** Publication catalog. It never awards, spends or converts KPI points. */
final class PremiosPublicacionesController
{
    private const FIELDS = 'p.id_premio,p.titulo,p.descripcion,p.id_imagen,p.puntos_requeridos,p.stock_disponible,p.stock_ilimitado,
        p.inicio_en,p.fin_en,p.estado_publicacion,p.modalidad_obtencion,p.destino_tipo,p.destinatarios_json,
        p.regla_premiacion_json,p.periodo_tipo,p.periodo_clave,p.cupos_premiacion,p.limite_por_trabajador,
        p.indicaciones_entrega,p.es_privado,p.eliminado_en,p.creado_en,p.actualizado_en,
        GREATEST(0,TIMESTAMPDIFF(SECOND,NOW(),p.fin_en)) AS segundos_restantes,
        CASE WHEN p.eliminado_en IS NOT NULL THEN "ELIMINADO"
             WHEN p.estado_publicacion="BORRADOR" THEN "BORRADOR"
             WHEN p.estado_publicacion="DESACTIVADO" THEN "DESACTIVADO"
             WHEN p.fin_en IS NOT NULL AND p.fin_en<NOW() THEN "VENCIDO"
             WHEN p.inicio_en IS NOT NULL AND p.inicio_en>NOW() THEN "PROGRAMADO"
             ELSE "ACTIVO" END AS estado_efectivo';

    /** CLI scheduler: sends due notices once the configured start time arrives. */
    public static function dispatchScheduled(): int
    {
        $db=Database::getConnection();
        if (!(int)$db->query("SELECT GET_LOCK('sigd_prize_dispatch',0)")->fetchColumn()) return 0;
        try {
            $rows=$db->query('SELECT id_premio FROM wp_premios WHERE eliminado_en IS NULL
                AND estado_publicacion="PUBLICADO" AND inicio_en<=NOW()
                AND fin_en>=NOW() ORDER BY id_premio')->fetchAll(PDO::FETCH_COLUMN);
            foreach ($rows as $id) {
                Database::transaction(function(PDO $pdo) use($id): void {
                    $st=$pdo->prepare('SELECT titulo,destino_tipo,destinatarios_json FROM wp_premios
                        WHERE id_premio=? AND eliminado_en IS NULL AND estado_publicacion="PUBLICADO"
                        AND inicio_en<=NOW() AND fin_en>=NOW() FOR UPDATE');
                    $st->execute([(int)$id]);
                    $reward=$st->fetch(PDO::FETCH_ASSOC);
                    if ($reward) self::notifyAvailable($pdo,(int)$id,(string)$reward['titulo'],
                        (string)$reward['destino_tipo'],json_decode((string)$reward['destinatarios_json'],true) ?: []);
                });
            }
            return count($rows);
        } finally {
            $db->query("SELECT RELEASE_LOCK('sigd_prize_dispatch')");
        }
    }

    /** Hosting without cron: materialize due notices when this worker checks their inbox. */
    public static function dispatchDueForWorker(int $workerId): array
    {
        if ($workerId<1) return [];
        $db=Database::getConnection();
        $lockName='sigd_prize_worker_'.$workerId;
        $lock=$db->prepare('SELECT GET_LOCK(?,0)');
        $lock->execute([$lockName]);
        $locked=(bool)$lock->fetchColumn();
        try {
            $st=Database::getAttendanceConnection()->prepare('SELECT t.id_trabajador,t.id_cargo,t.id_agencia,t.estado,
                CASE WHEN EXISTS (SELECT 1 FROM usuarios u WHERE u.id_trabajador=t.id_trabajador AND u.id_rol=1)
                     THEN 1 ELSE 5 END AS id_rol FROM trabajadores t WHERE t.id_trabajador=?');
            $st->execute([$workerId]);
            $worker=$st->fetch(PDO::FETCH_ASSOC) ?: [];
            $eligible=[];
            if ($worker && $worker['estado']==='Activo' && (int)$worker['id_rol']!==1) {
                $rewards=$db->query('SELECT id_premio,titulo,destino_tipo,destinatarios_json FROM wp_premios
                    WHERE eliminado_en IS NULL AND estado_publicacion="PUBLICADO"
                    AND inicio_en<=NOW() AND fin_en>=NOW()')->fetchAll(PDO::FETCH_ASSOC);
                if ($locked) $insert=$db->prepare('INSERT INTO wp_notificaciones
                    (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id)
                    SELECT ?,"PREMIO_DISPONIBLE","Premio disponible",?,"premio",?
                    WHERE NOT EXISTS (SELECT 1 FROM wp_notificaciones WHERE id_trabajador=?
                        AND tipo="PREMIO_DISPONIBLE" AND referencia_tipo="premio" AND referencia_id=?)');
                foreach ($rewards as $reward) {
                    if (!self::visibleTo($reward,$worker)) continue;
                    $id=(int)$reward['id_premio'];
                    $eligible[]=$id;
                    if ($locked) $insert->execute([$workerId,'Ya puedes ver «'.$reward['titulo'].'» en Premios.',
                        $id,$workerId,$id]);
                }
            }
            return $eligible;
        } finally {
            if ($locked) {
                $release=$db->prepare('SELECT RELEASE_LOCK(?)');
                $release->execute([$lockName]);
            }
        }
    }

    public function adminList(Request $request, array $session): void
    {
        Authorization::require($session, 'premios.administrar');
        $rows = Database::getConnection()->query('SELECT '.self::FIELDS.' FROM wp_premios p WHERE p.eliminado_en IS NULL ORDER BY p.actualizado_en DESC,p.id_premio DESC')->fetchAll(PDO::FETCH_ASSOC);
        foreach ($rows as &$row) {
            $row['imagen_url'] = $row['id_imagen'] ? '/websiteplus-api/api/v1/premios/'.$row['id_premio'].'/imagen' : null;
            $row['regla_premiacion'] = !empty($row['regla_premiacion_json']) ? (json_decode((string)$row['regla_premiacion_json'], true) ?: new \stdClass()) : new \stdClass();
        }
        unset($row);
        $attendance=Database::getAttendanceConnection();
        $cargos=$attendance->query('SELECT id_cargo AS id,nombre FROM cargos WHERE id_cargo<>1 ORDER BY nombre')->fetchAll(PDO::FETCH_ASSOC);
        $agencias=$attendance->query('SELECT id_agencia AS id,nombre FROM agencias ORDER BY nombre')->fetchAll(PDO::FETCH_ASSOC);
        $workers=$attendance->query('SELECT t.id_trabajador AS id,CONCAT(t.nombres," ",t.apellidos) AS nombre,
            t.codigo_trabajador,c.nombre AS cargo,a.nombre AS agencia,t.id_cargo,t.id_agencia
            FROM trabajadores t JOIN cargos c ON c.id_cargo=t.id_cargo
            JOIN agencias a ON a.id_agencia=t.id_agencia
            WHERE t.estado="Activo" AND t.id_cargo<>1 AND NOT EXISTS (SELECT 1 FROM usuarios u WHERE u.id_trabajador=t.id_trabajador AND u.id_rol=1)
            ORDER BY t.nombres,t.apellidos LIMIT 500')->fetchAll(PDO::FETCH_ASSOC);
        Response::success(['premios'=>$rows,'total'=>count($rows),
            'destinatarios_catalogo'=>['cargos'=>$cargos,'agencias'=>$agencias,'trabajadores'=>$workers]]);
    }

    public function catalog(Request $request, array $session): void
    {
        Authorization::require($session, 'premios.ver', (int)($session['id_trabajador'] ?? 0));
        $rows = Database::getConnection()->query('SELECT '.self::FIELDS.' FROM wp_premios p WHERE p.eliminado_en IS NULL AND p.estado_publicacion="PUBLICADO" AND p.modalidad_obtencion<>"CANJE_PUNTOS" AND (p.inicio_en IS NULL OR p.inicio_en<=NOW()) AND (p.fin_en IS NULL OR p.fin_en>=NOW()) ORDER BY p.inicio_en DESC,p.id_premio DESC')->fetchAll(PDO::FETCH_ASSOC);
        $worker=self::workerForCatalog($session);
        $rows=array_values(array_filter($rows,static fn(array $row): bool => self::visibleTo($row,$worker)));
        foreach ($rows as &$row) {
            $row['imagen_url'] = $row['id_imagen'] ? '/websiteplus-api/api/v1/premios/'.$row['id_premio'].'/imagen' : null;
            $row['regla_premiacion'] = !empty($row['regla_premiacion_json']) ? (json_decode((string)$row['regla_premiacion_json'], true) ?: new \stdClass()) : new \stdClass();
            unset($row['destinatarios_json']);
        }
        unset($row);
        Response::success(['premios'=>$rows,'total'=>count($rows)]);
    }

    public function detail(Request $request, array $session, int $id): void
    {
        $admin = Authorization::allows($session, 'premios.administrar');
        if (!$admin) Authorization::require($session, 'premios.ver', (int)($session['id_trabajador'] ?? 0));
        $st=Database::getConnection()->prepare('SELECT '.self::FIELDS.' FROM wp_premios p WHERE p.id_premio=? AND p.eliminado_en IS NULL');
        $st->execute([$id]); $row=$st->fetch(PDO::FETCH_ASSOC);
        if (!$row || (!$admin && ($row['estado_efectivo'] !== 'ACTIVO'
            || !self::visibleTo($row,self::workerForCatalog($session))))) Response::error('Premio no disponible',404,'NOT_FOUND');
        if (!$admin) unset($row['destinatarios_json']);
        $row['imagen_url']=$row['id_imagen'] ? '/websiteplus-api/api/v1/premios/'.$id.'/imagen' : null;
        $row['regla_premiacion'] = !empty($row['regla_premiacion_json']) ? (json_decode((string)$row['regla_premiacion_json'], true) ?: new \stdClass()) : new \stdClass();
        Response::success($row);
    }

    public function save(Request $request, array $session, ?int $id = null): void
    {
        Authorization::require($session, 'premios.administrar');
        $body = $request->getBody();
        $title=trim((string)$request->input('titulo',''));
        $description=trim((string)$request->input('descripcion',''));
        $state=(string)$request->input('estado_publicacion','BORRADOR');
        $destination=$request->input('destino_tipo',null);
        $recipientIds=$body['destinatarios']??null;
        if ($destination!==null || $recipientIds!==null || $id===null) {
            $destination=$destination ?? 'GENERAL';
            $recipientIds=$recipientIds ?? [];
            self::validateRecipients($destination,$recipientIds);
        }
        $start=self::date($request->input('inicio_en'));
        $end=self::date($request->input('fin_en'));
        if (mb_strlen($title)<3 || mb_strlen($title)>150 || mb_strlen($description)>10000 || $description===''
            || !in_array($state,['BORRADOR','PUBLICADO','DESACTIVADO'],true)) Response::error('Datos del premio invalidos',422,'VALIDATION_FAILED');
        if (($start===null)!==($end===null) || ($start!==null && $end<=$start)) Response::error('Vigencia invalida',422,'VALIDATION_FAILED');
        if ($state==='PUBLICADO' && ($start===null || $end===null)) Response::error('Inicio y vencimiento requeridos para publicar',422,'VALIDATION_FAILED');
        if ($state==='PUBLICADO' && $id===null) Response::error('Guarda el borrador y su imagen antes de publicar',422,'IMAGE_REQUIRED');

        $hasModalityInput = array_key_exists('modalidad_obtencion', $body) || $id === null;
        $modality = $hasModalityInput ? strtoupper(trim((string)($body['modalidad_obtencion'] ?? 'RANKING_POSICION'))) : null;
        if ($modality !== null && !in_array($modality, ['CANJE_PUNTOS', 'RANKING_POSICION', 'CUMPLIMIENTO_METAS', 'RECONOCIMIENTO_DIRECTO'], true)) {
            Response::error('Modalidad de obtención inválida', 422, 'VALIDATION_FAILED');
        }
        if ($modality === 'CANJE_PUNTOS' && $state === 'PUBLICADO') {
            Response::error('Publica el premio por ranking o metas; el canje por puntos está desactivado', 422, 'CANJE_DESACTIVADO');
        }

        $result=Database::transaction(function(PDO $pdo) use($id,$title,$description,$state,$start,$end,$session,$destination,$recipientIds,$body,$modality): int {
            $existing = null;
            if ($id !== null) {
                $lock=$pdo->prepare('SELECT * FROM wp_premios WHERE id_premio=? FOR UPDATE');
                $lock->execute([$id]); $existing=$lock->fetch(PDO::FETCH_ASSOC);
                if (!$existing || $existing['eliminado_en']!==null) Response::error('Premio no encontrado',404,'NOT_FOUND');
                if ($state==='PUBLICADO' && !$existing['id_imagen']) Response::error('Sube una imagen antes de publicar',422,'IMAGE_REQUIRED');
            }

            $effModality = $modality ?? (string)($existing['modalidad_obtencion'] ?? 'CANJE_PUNTOS');
            $target = $destination ?? (string)($existing['destino_tipo'] ?? 'GENERAL');
            $ids = $recipientIds ?? (json_decode((string)($existing['destinatarios_json'] ?? '[]'), true) ?: []);

            $pointsReq = array_key_exists('puntos_requeridos', $body)
                ? max(0, (int)$body['puntos_requeridos'])
                : (int)($existing['puntos_requeridos'] ?? 0);
            $stockUnlimited = array_key_exists('stock_ilimitado', $body)
                ? ((bool)$body['stock_ilimitado'] ? 1 : 0)
                : (int)($existing['stock_ilimitado'] ?? 1);
            $stockAvailable = array_key_exists('stock_disponible', $body)
                ? max(0, (int)$body['stock_disponible'])
                : (int)($existing['stock_disponible'] ?? 0);
            $cupos = array_key_exists('cupos_premiacion', $body)
                ? ($body['cupos_premiacion'] === null || $body['cupos_premiacion'] === '' ? null : max(0, (int)$body['cupos_premiacion']))
                : ($existing !== null && $existing['cupos_premiacion'] !== null ? (int)$existing['cupos_premiacion'] : null);
            $limitPerWorker = array_key_exists('limite_por_trabajador', $body)
                ? ($body['limite_por_trabajador'] === null || $body['limite_por_trabajador'] === '' ? null : max(1, (int)$body['limite_por_trabajador']))
                : ($existing !== null && $existing['limite_por_trabajador'] !== null ? (int)$existing['limite_por_trabajador'] : null);
            $instructions = array_key_exists('indicaciones_entrega', $body)
                ? (trim((string)($body['indicaciones_entrega'] ?? '')) ?: null)
                : ($existing['indicaciones_entrega'] ?? null);
            $isPrivate = array_key_exists('es_privado', $body)
                ? ((bool)$body['es_privado'] ? 1 : 0)
                : (int)($existing['es_privado'] ?? ($target === 'PERSONAS' ? 1 : 0));

            $periodKey = array_key_exists('periodo_clave', $body)
                ? (trim((string)($body['periodo_clave'] ?? '')) ?: null)
                : ($existing['periodo_clave'] ?? null);
            $periodType = $periodKey !== null ? 'MENSUAL' : null;
            if ($periodKey !== null && preg_match('/^20\d{2}-(0[1-9]|1[0-2])$/D', $periodKey) !== 1) {
                Response::error('Período de evaluación inválido (formato YYYY-MM)', 422, 'VALIDATION_FAILED');
            }

            $rawRule = array_key_exists('regla_premiacion', $body)
                ? $body['regla_premiacion']
                : (json_decode((string)($existing['regla_premiacion_json'] ?? 'null'), true));
            $validatedRule = self::validateAwardRule($effModality, $target, $rawRule, $periodKey, $pointsReq, $stockUnlimited, $stockAvailable, $cupos);
            $ruleJson = $validatedRule !== null ? json_encode($validatedRule, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR) : null;

            // Only CANJE_PUNTOS with positive points cost is enabled for legacy/new point redemption
            $activeFlag = ($state === 'PUBLICADO' && $effModality === 'CANJE_PUNTOS' && $pointsReq > 0) ? 1 : 0;

            if ($id===null) {
                $st=$pdo->prepare('INSERT INTO wp_premios
                    (titulo,descripcion,puntos_requeridos,stock_disponible,stock_ilimitado,activo,
                     estado_publicacion,modalidad_obtencion,destino_tipo,destinatarios_json,
                     regla_premiacion_json,periodo_tipo,periodo_clave,cupos_premiacion,
                     limite_por_trabajador,indicaciones_entrega,es_privado,
                     inicio_en,fin_en,fecha_inicio,fecha_fin,creado_por)
                    VALUES (?,?,?,?,?,?, ?,?,?,?, ?,?,?,?, ?,?,?, ?,?,?,?,?)');
                $st->execute([
                    $title,$description,$pointsReq,$stockAvailable,$stockUnlimited,$activeFlag,
                    $state,$effModality,$target,json_encode($ids,JSON_THROW_ON_ERROR),
                    $ruleJson,$periodType,$periodKey,$cupos,
                    $limitPerWorker,$instructions,$isPrivate,
                    $start,$end,$start?substr($start,0,10):null,$end?substr($end,0,10):null,$session['id_usuario']
                ]);
                return (int)$pdo->lastInsertId();
            }
            $st=$pdo->prepare('UPDATE wp_premios
                SET titulo=?,descripcion=?,puntos_requeridos=?,stock_disponible=?,stock_ilimitado=?,activo=?,
                    estado_publicacion=?,modalidad_obtencion=?,destino_tipo=?,destinatarios_json=?,
                    regla_premiacion_json=?,periodo_tipo=?,periodo_clave=?,cupos_premiacion=?,
                    limite_por_trabajador=?,indicaciones_entrega=?,es_privado=?,
                    inicio_en=?,fin_en=?,fecha_inicio=?,fecha_fin=?
                WHERE id_premio=?');
            $st->execute([
                $title,$description,$pointsReq,$stockAvailable,$stockUnlimited,$activeFlag,
                $state,$effModality,$target,json_encode($ids,JSON_THROW_ON_ERROR),
                $ruleJson,$periodType,$periodKey,$cupos,
                $limitPerWorker,$instructions,$isPrivate,
                $start,$end,$start?substr($start,0,10):null,$end?substr($end,0,10):null,$id
            ]);
            if ($state==='PUBLICADO' && $start!==null && $end!==null
                && $start<=date('Y-m-d H:i:s') && $end>=date('Y-m-d H:i:s')) {
                self::notifyAvailable($pdo,$id,$title,$target,$ids);
            }
            return $id;
        });
        AuditService::log('premios','publicacion_guardada','EXITO',(int)$session['id_usuario'],$session['username']??null,null,'wp_premios',$result,['estado'=>$state]);
        Response::success(['id_premio'=>$result], 'Premio guardado');
    }

    private static function validateAwardRule(
        string $modality,
        string $target,
        mixed $rawRule,
        ?string $periodKey,
        int $pointsReq,
        int $stockUnlimited,
        int $stockAvailable,
        ?int $cupos
    ): ?array {
        $rule = is_array($rawRule) ? $rawRule : [];
        if ($modality === 'RANKING_POSICION') {
            if ($periodKey === null) {
                Response::error('Selecciona el período mensual de evaluación para premios por ranking', 422, 'VALIDATION_FAILED');
            }
            $positions = $rule['posiciones'] ?? [1];
            if (!is_array($positions) || !$positions) {
                Response::error('Selecciona al menos una posición premiada del ranking', 422, 'VALIDATION_FAILED');
            }
            $cleanPos = [];
            foreach ($positions as $p) {
                $n = filter_var($p, FILTER_VALIDATE_INT);
                if (!$n || $n < 1 || $n > 100) {
                    Response::error('Posición de ranking inválida', 422, 'VALIDATION_FAILED');
                }
                $cleanPos[] = $n;
            }
            $cleanPos = array_values(array_unique($cleanPos));
            sort($cleanPos);
            $scope = strtoupper(trim((string)($rule['alcance_ranking'] ?? ($target === 'GENERAL' ? 'GENERAL' : 'GRUPO'))));
            if (!in_array($scope, ['GENERAL', 'GRUPO'], true)) {
                Response::error('Alcance de ranking inválido', 422, 'VALIDATION_FAILED');
            }
            if ($target === 'GENERAL') $scope = 'GENERAL';
            if ($cupos !== null && $cupos < 1) {
                Response::error('La cantidad de cupos debe ser al menos 1', 422, 'VALIDATION_FAILED');
            }
            return [
                'posiciones' => $cleanPos,
                'alcance_ranking' => $scope,
                'descontar_puntos' => !empty($rule['descontar_puntos']),
            ];
        }
        if ($modality === 'CUMPLIMIENTO_METAS') {
            if ($periodKey === null) {
                Response::error('Selecciona el período mensual de evaluación para premios por cumplimiento de metas', 422, 'VALIDATION_FAILED');
            }
            $minPct = isset($rule['min_porcentaje']) && $rule['min_porcentaje'] !== '' && $rule['min_porcentaje'] !== null
                ? (float)$rule['min_porcentaje'] : null;
            $minKpis = isset($rule['min_kpis_aprobados']) && $rule['min_kpis_aprobados'] !== '' && $rule['min_kpis_aprobados'] !== null
                ? (int)$rule['min_kpis_aprobados'] : null;
            $minPts = isset($rule['min_puntos_periodo']) && $rule['min_puntos_periodo'] !== '' && $rule['min_puntos_periodo'] !== null
                ? (int)$rule['min_puntos_periodo'] : null;
            if ($minPct === null && $minKpis === null && $minPts === null) {
                Response::error('Define al menos una condición verificable (porcentaje, metas o puntos del período)', 422, 'VALIDATION_FAILED');
            }
            if (($minPct !== null && ($minPct <= 0 || $minPct > 150))
                || ($minKpis !== null && $minKpis < 1)
                || ($minPts !== null && $minPts < 1)) {
                Response::error('Los criterios de cumplimiento de metas no son válidos', 422, 'VALIDATION_FAILED');
            }
            $out = [];
            if ($minPct !== null) $out['min_porcentaje'] = round($minPct, 2);
            if ($minKpis !== null) $out['min_kpis_aprobados'] = $minKpis;
            if ($minPts !== null) $out['min_puntos_periodo'] = $minPts;
            return $out;
        }
        if ($modality === 'CANJE_PUNTOS') {
            if ($stockUnlimited === 0 && $stockAvailable < 0) {
                Response::error('Stock inválido', 422, 'VALIDATION_FAILED');
            }
            return $pointsReq > 0 ? ['puntos_requeridos' => $pointsReq] : null;
        }
        return $rule ? $rule : null;
    }

    public function remove(Request $request, array $session, int $id): void
    {
        Authorization::require($session, 'premios.administrar');
        Database::transaction(function(PDO $db) use($id): void {
            $st=$db->prepare('UPDATE wp_premios SET eliminado_en=NOW(),estado_publicacion="DESACTIVADO",activo=0 WHERE id_premio=? AND eliminado_en IS NULL');
            $st->execute([$id]);
            if ($st->rowCount()!==1) Response::error('Premio no encontrado',404,'NOT_FOUND');
        });
        AuditService::log('premios','publicacion_eliminada','EXITO',(int)$session['id_usuario'],$session['username']??null,null,'wp_premios',$id);
        Response::success(['id_premio'=>$id]);
    }

    public function upload(Request $request, array $session, int $id): void
    {
        Authorization::require($session, 'premios.administrar');
        $file=$_FILES['imagen']??null;
        $max=(int)Config::get('premios.max_image_bytes',5242880);
        if (!is_array($file) || ($file['error']??UPLOAD_ERR_NO_FILE)!==UPLOAD_ERR_OK || ($file['size']??0)<1 || $file['size']>$max || !is_uploaded_file($file['tmp_name']??''))
            Response::error('Imagen ausente, demasiado grande o subida incompleta',422,'INVALID_IMAGE');
        $mime=(new \finfo(FILEINFO_MIME_TYPE))->file($file['tmp_name']);
        $extensions=['image/jpeg'=>'jpg','image/png'=>'png','image/webp'=>'webp'];
        if (!isset($extensions[$mime])) Response::error('Formato de imagen no permitido',422,'INVALID_IMAGE');
        $dimensions=@getimagesize($file['tmp_name']);
        if (!$dimensions || $dimensions[0]<1 || $dimensions[1]<1 || $dimensions[0]>5000 || $dimensions[1]>5000 || $dimensions[0]*$dimensions[1]>16000000 || $dimensions['mime']!==$mime)
            Response::error('Dimensiones o contenido invalidos',422,'INVALID_IMAGE');
        $db=Database::getConnection();
        $check=$db->prepare('SELECT id_premio FROM wp_premios WHERE id_premio=? AND eliminado_en IS NULL');
        $check->execute([$id]); if (!$check->fetchColumn()) Response::error('Premio no encontrado',404,'NOT_FOUND');
        $uuid=sprintf('%s-%s-4%s-%s-%s',bin2hex(random_bytes(4)),bin2hex(random_bytes(2)),substr(bin2hex(random_bytes(2)),1),bin2hex(random_bytes(2)),bin2hex(random_bytes(6)));
        $relative='premios/'.$uuid.'.'.$extensions[$mime];
        $root=dirname(__DIR__,2).'/storage/premios';
        if (!is_dir($root) && !mkdir($root,0700,true) && !is_dir($root)) Response::error('No se pudo preparar el almacenamiento',500);
        $path=$root.'/'.$uuid.'.'.$extensions[$mime];
        if (!move_uploaded_file($file['tmp_name'],$path)) Response::error('No se pudo guardar la imagen',500);
        chmod($path,0600);
        try {
            $imageId=Database::transaction(function(PDO $pdo) use($id,$uuid,$relative,$file,$mime,$path,$session): int {
                $lock=$pdo->prepare('SELECT id_premio FROM wp_premios WHERE id_premio=? AND eliminado_en IS NULL FOR UPDATE');
                $lock->execute([$id]); if (!$lock->fetchColumn()) Response::error('Premio no encontrado',404,'NOT_FOUND');
                $st=$pdo->prepare('INSERT INTO wp_archivos (uuid,ruta_relativa,nombre_original,mime,tamano_bytes,sha256,subido_por) VALUES (?,?,?,?,?,?,?)');
                $st->execute([$uuid,$relative,basename((string)$file['name']),$mime,(int)$file['size'],hash_file('sha256',$path),$session['id_usuario']]);
                $imageId=(int)$pdo->lastInsertId();
                $pdo->prepare('UPDATE wp_premios SET id_imagen=? WHERE id_premio=?')->execute([$imageId,$id]);
                return $imageId;
            });
        } catch (\Throwable $error) { @unlink($path); throw $error; }
        AuditService::log('premios','imagen_subida','EXITO',(int)$session['id_usuario'],$session['username']??null,null,'wp_premios',$id,['id_archivo'=>$imageId]);
        Response::success(['id_premio'=>$id,'id_imagen'=>$imageId,'imagen_url'=>'/websiteplus-api/api/v1/premios/'.$id.'/imagen']);
    }

    public function image(Request $request, array $session, int $id): void
    {
        $admin=Authorization::allows($session,'premios.administrar');
        if (!$admin) Authorization::require($session,'premios.ver',(int)($session['id_trabajador']??0));
        $st=Database::getConnection()->prepare('SELECT a.ruta_relativa,a.mime,a.tamano_bytes,a.sha256, p.eliminado_en,p.destino_tipo,p.destinatarios_json,
            CASE WHEN p.estado_publicacion="PUBLICADO" AND (p.inicio_en IS NULL OR p.inicio_en<=NOW()) AND (p.fin_en IS NULL OR p.fin_en>=NOW()) THEN 1 ELSE 0 END AS visible
            FROM wp_premios p JOIN wp_archivos a ON a.id_archivo=p.id_imagen AND a.eliminado_en IS NULL WHERE p.id_premio=?');
        $st->execute([$id]);$row=$st->fetch(PDO::FETCH_ASSOC);
        $hasWon = false;
        if (!$admin && !empty($session['id_trabajador'])) {
            $wonSt = Database::getConnection()->prepare('SELECT 1 FROM wp_premios_ganadores WHERE id_premio=? AND id_trabajador=? LIMIT 1');
            $wonSt->execute([$id, (int)$session['id_trabajador']]);
            $hasWon = (bool)$wonSt->fetchColumn();
        }
        if (!$row || (!$admin && !$hasWon && ($row['eliminado_en']!==null || !(int)$row['visible']
            || !self::visibleTo($row,self::workerForCatalog($session))))) Response::error('Imagen no disponible',404,'NOT_FOUND');
        if (!preg_match('#^premios/[a-f0-9-]{36}\.(jpg|png|webp)$#D',(string)$row['ruta_relativa'])) Response::error('Imagen no disponible',404,'NOT_FOUND');
        $path=dirname(__DIR__,2).'/storage/'.$row['ruta_relativa'];
        if (!is_file($path) || filesize($path)!==(int)$row['tamano_bytes']) Response::error('Imagen no disponible',404,'NOT_FOUND');
        header('Content-Type: '.$row['mime']);header('Content-Length: '.$row['tamano_bytes']);
        header('Cache-Control: private, no-store');header('X-Content-Type-Options: nosniff');
        readfile($path);exit;
    }

    private static function date(mixed $value): ?string
    {
        if ($value===null || $value==='') return null;
        if (!is_string($value) || !preg_match('/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/D',$value)) Response::error('Fecha invalida',422,'VALIDATION_FAILED');
        $date=\DateTimeImmutable::createFromFormat('!Y-m-d H:i:s',$value,new \DateTimeZone('America/Lima'));
        if (!$date || $date->format('Y-m-d H:i:s')!==$value) Response::error('Fecha invalida',422,'VALIDATION_FAILED');
        return $value;
    }

    private static function workerForCatalog(array $session): array
    {
        $id=(int)($session['id_trabajador']??0);
        if ($id<1) return [];
        $st=Database::getAttendanceConnection()->prepare('SELECT t.id_trabajador,t.id_cargo,t.id_agencia,t.estado,
            COALESCE((SELECT MIN(u.id_rol) FROM usuarios u WHERE u.id_trabajador=t.id_trabajador),0) AS id_rol
            FROM trabajadores t WHERE t.id_trabajador=? LIMIT 1');
        $st->execute([$id]);
        return $st->fetch(PDO::FETCH_ASSOC) ?: [];
    }

    private static function visibleTo(array $reward, array $worker): bool
    {
        if (!$worker || $worker['estado']!=='Activo') return false;
        $type=(string)($reward['destino_tipo']??'GENERAL');
        if ($type==='GENERAL') return true;
        // An administrator may preview the general catalog but is never a private recipient.
        if ((int)$worker['id_rol']===1) return false;
        $ids=json_decode((string)($reward['destinatarios_json']??'[]'),true);
        if (!is_array($ids)) return false;
        $column=match($type) {
            'CARGOS'=>'id_cargo',
            'AGENCIAS'=>'id_agencia',
            'PERSONAS'=>'id_trabajador',
            default=>null
        };
        return $column!==null && in_array((int)$worker[$column],$ids,true);
    }

    private static function validateRecipients(mixed $type, mixed $ids): void
    {
        if (!is_string($type) || !in_array($type,['GENERAL','CARGOS','AGENCIAS','PERSONAS'],true)
            || !is_array($ids) || count($ids)>50 || array_values($ids)!==$ids) {
            Response::error('Destinatarios inválidos',422,'VALIDATION_FAILED');
        }
        if ($type==='GENERAL') {
            if ($ids!==[]) Response::error('La publicación general no lleva destinatarios',422,'VALIDATION_FAILED');
            return;
        }
        if ($ids===[]) Response::error('Selecciona al menos un destinatario',422,'VALIDATION_FAILED');
        foreach ($ids as $id) {
            if (!is_int($id) || $id<1 || $id>2147483647) Response::error('Identificador de destinatario inválido',422,'VALIDATION_FAILED');
        }
        $unique=array_values(array_unique($ids));
        if (count($unique)!==count($ids)) Response::error('Destinatarios repetidos',422,'VALIDATION_FAILED');
        $table=match($type) {'CARGOS'=>'cargos','AGENCIAS'=>'agencias','PERSONAS'=>'trabajadores'};
        $column=match($type) {'CARGOS'=>'id_cargo','AGENCIAS'=>'id_agencia','PERSONAS'=>'id_trabajador'};
        $marks=implode(',',array_fill(0,count($ids),'?'));
        $extra=$type==='PERSONAS' ? ' AND estado="Activo" AND NOT EXISTS
            (SELECT 1 FROM usuarios u WHERE u.id_trabajador=trabajadores.id_trabajador AND u.id_rol=1)' : '';
        $st=Database::getAttendanceConnection()->prepare("SELECT COUNT(*) FROM $table WHERE $column IN ($marks)$extra");
        $st->execute($ids);
        if ((int)$st->fetchColumn()!==count($ids)) Response::error('Algún destinatario no existe o no está activo',422,'VALIDATION_FAILED');
    }

    private static function notifyAvailable(PDO $pdo, int $prizeId, string $title, string $type, array $ids): void
    {
        $workers=Database::getAttendanceConnection()->query('SELECT t.id_trabajador,t.id_cargo,t.id_agencia
            FROM trabajadores t WHERE t.estado="Activo" AND EXISTS
            (SELECT 1 FROM usuarios u WHERE u.id_trabajador=t.id_trabajador AND u.id_rol<>1)')->fetchAll(PDO::FETCH_ASSOC);
        $eligible=[];
        foreach ($workers as $worker) {
            if (self::visibleTo(['destino_tipo'=>$type,'destinatarios_json'=>json_encode($ids,JSON_THROW_ON_ERROR)],
                $worker+['estado'=>'Activo','id_rol'=>5])) $eligible[]=(int)$worker['id_trabajador'];
        }
        $insert=$pdo->prepare('INSERT INTO wp_notificaciones
            (id_trabajador,tipo,titulo,mensaje,referencia_tipo,referencia_id)
            SELECT ?,"PREMIO_DISPONIBLE",?,?,"premio",?
            WHERE NOT EXISTS (SELECT 1 FROM wp_notificaciones WHERE id_trabajador=? AND tipo="PREMIO_DISPONIBLE"
                AND referencia_tipo="premio" AND referencia_id=?)');
        foreach ($eligible as $workerId) {
            $insert->execute([$workerId,'Premio disponible',
                'Ya puedes ver «'.$title.'» en Premios.', $prizeId,$workerId,$prizeId]);
        }
    }
}
