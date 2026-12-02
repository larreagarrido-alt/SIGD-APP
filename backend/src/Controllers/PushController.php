<?php
declare(strict_types=1);

namespace WebSitePlus\Controllers;

use WebSitePlus\Core\Database;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;

/** Registra únicamente el teléfono de la cuenta autenticada. */
final class PushController
{
    private static function device(Request $request): string
    {
        $uid = trim((string)$request->getDeviceUid());
        if (preg_match('/^[a-f0-9-]{36}$/iD', $uid) !== 1) {
            Response::error('Identificador de dispositivo inválido', 422, 'VALIDATION_FAILED');
        }
        return $uid;
    }

    public function register(Request $request, array $session): void
    {
        $uid = self::device($request);
        $token = trim((string)$request->input('token', ''));
        // FCM tokens are opaque. Their alphabet can include '_' or '=' and can
        // change; only reject empty, oversized or whitespace/control input.
        if (strlen($token) < 20 || strlen($token) > 512
            || preg_match('/[\x00-\x20\x7f]/', $token) === 1) {
            Response::error('Token push inválido', 422, 'VALIDATION_FAILED');
        }
        $userId = (int)($session['id_usuario'] ?? 0);
        if ($userId <= 0 || (int)($session['id_trabajador'] ?? 0) <= 0) {
            Response::error('Cuenta no vinculada', 403, 'FORBIDDEN');
        }
        $db = Database::getConnection();
        $hash = hash('sha256', $token);
        $db->beginTransaction();
        try {
            // Si la misma instalación cambió de cuenta, no seguirá recibiendo avisos de la anterior.
            $clear = $db->prepare('UPDATE wp_push_dispositivos SET token=NULL, token_hash=NULL
                WHERE token_hash=? AND device_uid<>?');
            $clear->execute([$hash, $uid]);
            $save = $db->prepare('INSERT INTO wp_push_dispositivos
                (device_uid,id_usuario,token,token_hash) VALUES (?,?,?,?)
                ON DUPLICATE KEY UPDATE id_usuario=VALUES(id_usuario),token=VALUES(token),
                    token_hash=VALUES(token_hash),actualizado_en=NOW()');
            $save->execute([$uid, $userId, $token, $hash]);
            $db->commit();
        } catch (\Throwable $e) {
            $db->rollBack();
            throw $e;
        }
        Response::success(['registrado' => true]);
    }

    public function remove(Request $request, array $session): void
    {
        $uid = self::device($request);
        self::clearForSession($uid, (int)$session['id_usuario']);
        Response::success(['registrado' => false]);
    }

    public static function clearForSession(string $uid, int $userId): void
    {
        if ($userId <= 0 || preg_match('/^[a-f0-9-]{36}$/iD', $uid) !== 1) return;
        $st = Database::getConnection()->prepare('UPDATE wp_push_dispositivos
            SET token=NULL,token_hash=NULL WHERE device_uid=? AND id_usuario=?');
        $st->execute([$uid, $userId]);
    }
}
