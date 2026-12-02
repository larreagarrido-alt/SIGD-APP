<?php
declare(strict_types=1);

// Ejecutar solo desde el programador del servidor, fuera de public_html.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
date_default_timezone_set('America/Lima');
require dirname(__DIR__).'/src/Core/Autoloader.php';
\WebSitePlus\Core\Autoloader::register();

use WebSitePlus\Controllers\NotificationsController;
use WebSitePlus\Core\Database;
use WebSitePlus\Kpi\KpiMonthlyAutoClose;
use WebSitePlus\Push\FcmPushService;

$db = Database::getConnection();
// El cierre del mes terminado no depende de que alguien abra Ranking.
// Omite meses con evaluaciones o empates pendientes; no toca meses de prueba previos al inicio oficial.
try { KpiMonthlyAutoClose::run(); }
catch (Throwable $error) { error_log('SIGD monthly close unavailable: '.get_class($error)); }
$staffSync = NotificationsController::syncKpiDueForAllActiveWorkers();
$created = $staffSync['created'];
$created = array_merge($created, NotificationsController::syncTeamKpiDueForAdmins());
// Reintento de fallos recientes, sin revivir pruebas anteriores al inicio oficial.
$pending = $db->prepare('SELECT id_notificacion FROM wp_notificaciones
    WHERE enviada_push=0 AND creado_en>=? AND creado_en>=NOW()-INTERVAL 7 DAY AND tipo IN
    ("KPI_POR_VENCER","KPI_VENCIDO","KPI_REVISADO","AVISO_GENERAL")
    ORDER BY id_notificacion ASC LIMIT 200');
$pending->execute([\WebSitePlus\Kpi\KpiOfficialScore::LAUNCH_DATE]);
$created = array_merge($created, $pending->fetchAll(PDO::FETCH_COLUMN));
$sent = FcmPushService::dispatchIds($created);
echo 'Avisos preparados: '.count(array_unique($created)).'; aceptados por FCM: '.$sent.PHP_EOL;
