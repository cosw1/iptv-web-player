<?php
error_reporting(0);
header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: *');

$SERVERS = [
    'srv1' => 'http://mtv.bo:80'
];

$srv  = trim($_POST['server'] ?? 'srv1');
$user = trim($_POST['username'] ?? '');
$pass = trim($_POST['password'] ?? '');
$act  = trim($_POST['action'] ?? '');
$cat  = trim($_POST['category_id'] ?? '');
$vod  = trim($_POST['vod_id'] ?? '');
$ser  = trim($_POST['series_id'] ?? '');

if (!isset($SERVERS[$srv]) || empty($user) || empty($pass)) {
    echo json_encode(['error' => 'Datos incompletos o servidor inválido.']);
    exit;
}

$dns = rtrim($SERVERS[$srv], '/');
$url = "{$dns}/player_api.php?username=" . urlencode($user) . "&password=" . urlencode($pass);
if ($act) $url .= "&action=" . urlencode($act);
if ($cat) $url .= "&category_id=" . urlencode($cat);
if ($vod) $url .= "&vod_id=" . urlencode($vod);
if ($ser) $url .= "&series_id=" . urlencode($ser);

$opts = [
    'http' => [
        'method' => 'GET',
        'header' => "User-Agent: IPTVSmartersPlayer/1.0\r\n",
        'timeout' => 15,
        'ignore_errors' => true
    ],
    'ssl' => [
        'verify_peer' => false,
        'verify_peer_name' => false
    ]
];

$context = stream_context_create($opts);
$res = @file_get_contents($url, false, $context);

if (!$res) {
    echo json_encode(['error' => 'No se pudo conectar con http://mtv.bo:80 (verifica tu internet o si el DNS está activo).']);
    exit;
}

$data = json_decode($res, true);

if (!$data) {
    echo json_encode(['error' => 'El servidor Mas tv respondió con formato inválido (posible bloqueo o DNS incorrecto).']);
    exit;
}

if (!$act && isset($data['user_info'])) {
    $data['stream_base'] = $dns;
}

echo json_encode($data);
