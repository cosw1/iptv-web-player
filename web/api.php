<?php
error_reporting(0);
header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: https://coswbo.com');
header('Access-Control-Allow-Methods: POST, OPTIONS');

$servers = [
    'srv1' => 'http://mtv.bo:80',
    'srv2' => 'http://gxmax.biz:80',
    'srv3' => 'https://flowpremium.digital:2087',
];

if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
    http_response_code(204);
    exit;
}

$server = $_POST['server'] ?? 'srv1';
if (!is_string($server) || !isset($servers[trim($server)])) {
    http_response_code(400);
    echo json_encode(['error' => 'Servidor no válido']);
    exit;
}
$server = trim($server);

$username = $_POST['username'] ?? '';
$password = $_POST['password'] ?? '';
if (!is_string($username) || !is_string($password)) {
    http_response_code(400);
    echo json_encode(['error' => 'Datos de acceso no válidos']);
    exit;
}
$username = trim($username);
$password = trim($password);
if ($username === '' || $password === '') {
    http_response_code(400);
    echo json_encode(['error' => 'Faltan usuario o contraseña']);
    exit;
}

$dns = rtrim($servers[$server], '/');
$query = ['username' => $username, 'password' => $password];
foreach (['action', 'category_id', 'vod_id', 'series_id', 'stream_id', 'limit'] as $parameter) {
    if (isset($_POST[$parameter]) && !is_string($_POST[$parameter])) {
        http_response_code(400);
        echo json_encode(['error' => 'Parámetros no válidos']);
        exit;
    }
    if (isset($_POST[$parameter]) && $_POST[$parameter] !== '') {
        $query[$parameter] = trim($_POST[$parameter]);
    }
}
if (isset($query['stream_id']) && !preg_match('/^\d+$/', $query['stream_id'])) {
    http_response_code(400);
    echo json_encode(['error' => 'Canal no válido']);
    exit;
}
if (isset($query['limit']) && (!preg_match('/^\d{1,3}$/', $query['limit']) || (int) $query['limit'] < 1 || (int) $query['limit'] > 100)) {
    http_response_code(400);
    echo json_encode(['error' => 'Límite no válido']);
    exit;
}
$url = $dns . '/player_api.php?' . http_build_query($query, '', '&', PHP_QUERY_RFC3986);

$ctx = stream_context_create([
    'http' => ['method' => 'GET', 'header' => "User-Agent: Mozilla/5.0\r\n", 'timeout' => 15, 'ignore_errors' => true],
]);

$res = @file_get_contents($url, false, $ctx);
if ($res === false) {
    http_response_code(502);
    echo json_encode(['error' => 'Sin respuesta del servidor']);
    exit;
}

$data = json_decode($res, true);
if (json_last_error() !== JSON_ERROR_NONE) {
    http_response_code(502);
    echo json_encode(['error' => 'Respuesta inválida del servidor']);
    exit;
}

if (!isset($query['action']) && isset($data['user_info'])) $data['stream_base'] = $dns;
echo json_encode($data);
