<?php
error_reporting(0);
set_time_limit(0);

$servers = [
    'srv1' => 'http://mtv.bo:80',
    'srv2' => 'http://gxmax.biz:80',
    'srv3' => 'https://flowpremium.digital:2087',
];
$server = $_GET['s'] ?? 'srv1';
$type = $_GET['t'] ?? 'movie';
$user = $_GET['u'] ?? '';
$pass = $_GET['p'] ?? '';
$id = $_GET['id'] ?? '';
$ext = $_GET['ext'] ?? 'mp4';

if (!is_string($server) || !is_string($type) || !is_string($user) || !is_string($pass)
    || !is_string($id) || !is_string($ext)) {
    http_response_code(400);
    exit;
}
$server = trim($server);
$user = trim($user);
$pass = trim($pass);
$ext = strtolower($ext);

if (!isset($servers[$server]) || !in_array($type, ['movie', 'series', 'live'], true)
    || !preg_match('/^\d+$/', $id) || !preg_match('/^[a-z0-9]{1,8}$/', $ext)
    || $user === '' || $pass === '') {
    http_response_code(400);
    exit;
}

$dns = rtrim($servers[$server], '/');
$url = $dns . '/' . $type . '/' . rawurlencode($user) . '/' . rawurlencode($pass) . '/' . $id . '.' . $ext;

$headers = ["User-Agent: IPTVSmartersPlayer/1.0"];
if (isset($_SERVER['HTTP_RANGE'])) {
    $headers[] = "Range: " . $_SERVER['HTTP_RANGE'];
}

$ch = curl_init($url);
if ($ch === false) {
    http_response_code(500);
    exit;
}
curl_setopt_array($ch, [
    CURLOPT_HTTPHEADER     => $headers,
    CURLOPT_FOLLOWLOCATION => true,
    CURLOPT_REDIR_PROTOCOLS => CURLPROTO_HTTP | CURLPROTO_HTTPS,
    CURLOPT_CONNECTTIMEOUT => 15,
    CURLOPT_RETURNTRANSFER => false,
    CURLOPT_HEADERFUNCTION => function($ch, $header) {
        $len = strlen($header);
        if (preg_match('/^(HTTP\/|Content-Type:|Content-Length:|Content-Range:|Accept-Ranges:)/i', $header)) {
            header(trim($header));
        }
        return $len;
    }
]);
$result = curl_exec($ch);
if ($result === false) {
    http_response_code(502);
}
curl_close($ch);
