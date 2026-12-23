<?php
error_reporting(0);
set_time_limit(0);

$SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
$srv  = $_GET['s'] ?? 'srv1';
$type = $_GET['t'] ?? 'movie';
$user = $_GET['u'] ?? '';
$pass = $_GET['p'] ?? '';
$id   = $_GET['id'] ?? '';
$ext  = $_GET['ext'] ?? 'mp4';

if (!isset($SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
    http_response_code(400);
    exit;
}

$dns = rtrim($SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
$url = "{$dns}/{$type}/" . urlencode($user) . "/" . urlencode($pass) . "/{$id}.{$ext}";

$headers = ["User-Agent: IPTVSmartersPlayer/1.0"];
if (isset($_SERVER['HTTP_RANGE'])) {
    $headers[] = "Range: " . $_SERVER['HTTP_RANGE'];
}

$ch = curl_init($url);
curl_setopt_array($ch, [
    CURLOPT_HTTPHEADER     => $headers,
    CURLOPT_FOLLOWLOCATION => true,
    CURLOPT_SSL_VERIFYPEER => false,
    CURLOPT_RETURNTRANSFER => false,
    CURLOPT_HEADERFUNCTION => function($ch, $header) {
        $len = strlen($header);
        if (preg_match('/^(HTTP\/|Content-Type:|Content-Length:|Content-Range:|Accept-Ranges:)/i', $header)) {
            header(trim($header));
        }
        return $len;
    }
]);
curl_exec($ch);
curl_close($ch);
