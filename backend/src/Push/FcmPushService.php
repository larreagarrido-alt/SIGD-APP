<?php
declare(strict_types=1);

namespace WebSitePlus\Push;

use PDO;
use WebSitePlus\Core\Config;
use WebSitePlus\Core\Database;

/** Envío FCM HTTP v1 desde el backend privado; nunca expone la clave al APK. */
final class FcmPushService
{
    private static ?string $oauthToken = null;
    private static int $oauthExpires = 0;

    public static function dispatchIds(array $ids): int
    {
        $ids = array_values(array_unique(array_filter(array_map('intval', $ids), static fn(int $id): bool => $id > 0)));
        if (!$ids || !self::credentials()) return 0;
        $db = Database::getConnection();
        $params = implode(',', array_fill(0, count($ids), '?'));
        $notices = $db->prepare("SELECT id_notificacion,id_trabajador,tipo,titulo,mensaje
            FROM wp_notificaciones WHERE enviada_push=0 AND id_notificacion IN ($params)");
        $notices->execute($ids);
        $tokens = $db->prepare('SELECT p.id_push,p.token FROM wp_push_dispositivos p
            JOIN usuarios u ON u.id_usuario=p.id_usuario
            JOIN trabajadores t ON t.id_trabajador=u.id_trabajador
            LEFT JOIN wp_situacion_laboral sl ON sl.id_trabajador=t.id_trabajador
            WHERE u.id_trabajador=? AND t.estado="Activo"
              AND (sl.situacion IS NULL OR sl.situacion="VIGENTE") AND p.token IS NOT NULL');
        $sent = $db->prepare('UPDATE wp_notificaciones SET enviada_push=1 WHERE id_notificacion=? AND enviada_push=0');
        $invalidate = $db->prepare('UPDATE wp_push_dispositivos SET token=NULL,token_hash=NULL WHERE id_push=?');
        $count = 0;
        foreach ($notices->fetchAll(PDO::FETCH_ASSOC) as $notice) {
            $tokens->execute([(int)$notice['id_trabajador']]);
            $devices = $tokens->fetchAll(PDO::FETCH_ASSOC);
            if (!$devices) continue;
            $delivered = false;
            $failed = false;
            foreach ($devices as $device) {
                $result = self::send((string)$device['token'], $notice);
                if ($result === 'SENT') $delivered = true;
                elseif ($result === 'INVALID') $invalidate->execute([(int)$device['id_push']]);
                else $failed = true;
            }
            // FCM accepted every valid device; this flag is not a read receipt.
            if ($delivered && !$failed) {
                $sent->execute([(int)$notice['id_notificacion']]);
                $count++;
            }
        }
        return $count;
    }

    private static function credentials(): ?array
    {
        $path = (string)Config::get('push.service_account_path',
            dirname(__DIR__, 2).'/config/firebase-service-account.json');
        if (!is_file($path) || !is_readable($path)) return null;
        $json = json_decode((string)file_get_contents($path), true);
        if (!is_array($json) || ($json['type'] ?? '') !== 'service_account'
            || ($json['project_id'] ?? '') !== 'sigd-88eb2'
            || empty($json['client_email']) || empty($json['private_key'])) return null;
        return $json;
    }

    private static function oauth(array $key): ?string
    {
        if (self::$oauthToken !== null && time() < self::$oauthExpires) return self::$oauthToken;
        if (!function_exists('curl_init') || !function_exists('openssl_sign')) return null;
        $now = time();
        $header = self::base64url(json_encode(['alg'=>'RS256','typ'=>'JWT'], JSON_THROW_ON_ERROR));
        $claims = self::base64url(json_encode([
            'iss'=>$key['client_email'], 'scope'=>'https://www.googleapis.com/auth/firebase.messaging',
            'aud'=>'https://oauth2.googleapis.com/token', 'iat'=>$now, 'exp'=>$now+3600,
        ], JSON_THROW_ON_ERROR));
        $unsigned = $header.'.'.$claims;
        $private = openssl_pkey_get_private((string)$key['private_key']);
        if ($private === false || !openssl_sign($unsigned, $signature, $private, OPENSSL_ALGO_SHA256)) return null;
        $assertion = $unsigned.'.'.self::base64url($signature);
        $curl = curl_init('https://oauth2.googleapis.com/token');
        curl_setopt_array($curl, [CURLOPT_RETURNTRANSFER=>true,CURLOPT_POST=>true,
            CURLOPT_POSTFIELDS=>http_build_query(['grant_type'=>'urn:ietf:params:oauth:grant-type:jwt-bearer',
                'assertion'=>$assertion]), CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>12]);
        $raw = curl_exec($curl);
        $status = (int)curl_getinfo($curl, CURLINFO_RESPONSE_CODE);
        curl_close($curl);
        if (!is_string($raw) || $status !== 200) return null;
        $result = json_decode($raw, true);
        if (!is_array($result) || empty($result['access_token'])) return null;
        self::$oauthToken = (string)$result['access_token'];
        self::$oauthExpires = $now + max(60, (int)($result['expires_in'] ?? 3600) - 120);
        return self::$oauthToken;
    }

    private static function send(string $token, array $notice): string
    {
        $key = self::credentials();
        $access = $key ? self::oauth($key) : null;
        if ($access === null) return 'RETRY';
        $message = self::payloadForNotice($token, $notice);
        $curl = curl_init('https://fcm.googleapis.com/v1/projects/sigd-88eb2/messages:send');
        curl_setopt_array($curl, [CURLOPT_RETURNTRANSFER=>true,CURLOPT_POST=>true,
            CURLOPT_POSTFIELDS=>json_encode($message, JSON_THROW_ON_ERROR),
            CURLOPT_HTTPHEADER=>['Authorization: Bearer '.$access,'Content-Type: application/json'],
            CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>12]);
        $raw = curl_exec($curl);
        $status = (int)curl_getinfo($curl, CURLINFO_RESPONSE_CODE);
        curl_close($curl);
        if ($status === 200) return 'SENT';
        if (($status === 404 || $status === 410) && self::unregisteredToken($raw)) return 'INVALID';
        // A 404 can also mean a bad project/configuration. Keep its token for retry.
        error_log('SIGD FCM send failed: HTTP '.$status);
        return 'RETRY';
    }

    public static function unregisteredToken($raw): bool
    {
        $error = is_string($raw) ? json_decode($raw, true) : null;
        if (!is_array($error)) return false;
        foreach (($error['error']['details'] ?? []) as $detail) {
            if (($detail['errorCode'] ?? null) === 'UNREGISTERED') return true;
        }
        return false;
    }

    /** Data-only para verificar la cuenta y sus preferencias antes de mostrarlo en Android. */
    public static function payloadForNotice(string $token, array $notice): array
    {
        return ['message'=>[
            'token'=>$token,
            'data'=>['notice_id'=>(string)$notice['id_notificacion'],
                'worker_id'=>(string)$notice['id_trabajador'],'type'=>(string)$notice['tipo'],
                'title'=>(string)$notice['titulo'],'body'=>(string)$notice['mensaje']],
            'android'=>['priority'=>'HIGH'],
        ]];
    }

    private static function base64url(string $input): string
    {
        return rtrim(strtr(base64_encode($input), '+/', '-_'), '=');
    }
}
