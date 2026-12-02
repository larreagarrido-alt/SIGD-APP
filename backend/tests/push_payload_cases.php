<?php
declare(strict_types=1);

require dirname(__DIR__).'/src/Core/Autoloader.php';
\WebSitePlus\Core\Autoloader::register();

$payload = \WebSitePlus\Push\FcmPushService::payloadForNotice('synthetic-token', [
    'id_notificacion'=>42,
    'id_trabajador'=>12,
    'tipo'=>'KPI_VENCIDO',
    'titulo'=>'Tu KPI está vencido',
    'mensaje'=>'Revisa Mis KPI.',
]);
$message = $payload['message'] ?? [];
$data = $message['data'] ?? [];
if (($message['token'] ?? null) !== 'synthetic-token'
    || isset($message['notification'])
    || ($message['android']['priority'] ?? null) !== 'HIGH'
    || ($data['worker_id'] ?? null) !== '12'
    || ($data['notice_id'] ?? null) !== '42'
    || ($data['type'] ?? null) !== 'KPI_VENCIDO'
    || ($data['title'] ?? null) !== 'Tu KPI está vencido'
    || ($data['body'] ?? null) !== 'Revisa Mis KPI.') {
    throw new RuntimeException('FCM payload must be high-priority data for the authenticated worker');
}
if (!\WebSitePlus\Push\FcmPushService::unregisteredToken('{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}')
    || \WebSitePlus\Push\FcmPushService::unregisteredToken('{"error":{"status":"NOT_FOUND","message":"Project not found"}}')) {
    throw new RuntimeException('A missing Firebase project must not invalidate device tokens');
}
echo "FCM data-only payload case passed\n";
