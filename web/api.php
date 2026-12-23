<?php
error_reporting(0);
header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: https://coswbo.com');

$SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
$srv  = trim($_POST['server'] ?? 'srv1');
$user = urlencode(trim($_POST['username'] ?? ''));
$pass = urlencode(trim($_POST['password'] ?? ''));
$act  = urlencode(trim($_POST['action'] ?? ''));
$cat  = urlencode(trim($_POST['category_id'] ?? ''));
$vod  = urlencode(trim($_POST['vod_id'] ?? ''));
$ser  = urlencode(trim($_POST['series_id'] ?? ''));

if (!isset($SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
    echo json_encode(['error' => 'Datos incompletos']);
    exit;
}

$dns = rtrim($SERVERS = ["srv1" => "http://mtv.bo:80", "srv2" => "http://gxmax.biz:80", "srv3" => "https://flowpremium.digital:2087"];
$url = $dns . '/player_api.php?username=' . $user . '&password=' . $pass;
if ($act) $url .= '&action=' . $act;
if ($cat) $url .= '&category_id=' . $cat;
if ($vod) $url .= '&vod_id=' . $vod;
if ($ser) $url .= '&series_id=' . $ser;

$ctx = stream_context_create([
    'http' => ['method' => 'GET', 'header' => "User-Agent: Mozilla/5.0\r\n", 'timeout' => 15, 'ignore_errors' => true],
    'ssl'  => ['verify_peer' => false, 'verify_peer_name' => false]
]);

$res = @file_get_contents($url, false, $ctx);
if (!$res) {
    echo json_encode(['error' => 'Sin respuesta del servidor']);
    exit;
}

$data = json_decode($res, true);
if (!$data) {
    echo json_encode(['error' => 'Respuesta inválida', 'raw' => substr($res, 0, 120)]);
    exit;
}

if (!$act && isset($data['user_info'])) $data['stream_base'] = $dns;
echo json_encode($data);
