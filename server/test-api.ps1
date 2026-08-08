# MVS Messenger - REST API smoke test
# Run:  powershell -ExecutionPolicy Bypass -File .\test-api.ps1
# The server must already be running in another window (.\gradlew.bat bootRun)
#
# NOTE: this file is intentionally pure ASCII. Windows PowerShell 5.1 reads .ps1
# as ANSI, so any UTF-8 multibyte character here would be mangled and break the
# parser. Keeping it ASCII makes the script encoding-independent.

$base = "http://localhost:8080"
$json = "application/json; charset=utf-8"

function Step($n, $text) { Write-Host "`n[$n] $text" -ForegroundColor Cyan }
function Ok($text)       { Write-Host "  OK   $text" -ForegroundColor Green }
function Warn($text)     { Write-Host "  SKIP $text" -ForegroundColor Yellow }
function Fail($text)     { Write-Host "  FAIL $text" -ForegroundColor Red }

$bodyViktoria = '{"username":"viktoria","displayName":"Viktoria","password":"secret123"}'
$bodyIvan     = '{"username":"ivan","displayName":"Ivan","password":"secret123"}'

Step 1 "Register user 'viktoria'"
try {
    $reg = Invoke-RestMethod -Uri "$base/api/auth/register" -Method Post -ContentType $json -Body $bodyViktoria
    Ok "id=$($reg.user.id)"
} catch {
    Warn "already registered (normal on re-run)"
}

Step 2 "Register user 'ivan'"
try {
    $reg2 = Invoke-RestMethod -Uri "$base/api/auth/register" -Method Post -ContentType $json -Body $bodyIvan
    Ok "id=$($reg2.user.id)"
} catch {
    Warn "already registered"
}

Step 3 "Login as 'viktoria'"
try {
    $login = Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType $json -Body '{"username":"viktoria","password":"secret123"}'
    $token = $login.token
    Ok "JWT received, length $($token.Length)"
} catch {
    Fail "login failed: $($_.Exception.Message)"
    exit 1
}

Step 4 "GET /api/users with token"
try {
    $users = Invoke-RestMethod -Uri "$base/api/users" -Headers @{ Authorization = "Bearer $token" }
    Ok "contacts returned: $(@($users).Count)"
    foreach ($u in @($users)) { Write-Host "       - $($u.displayName) (@$($u.username))" }
} catch {
    Fail "could not load contacts: $($_.Exception.Message)"
}

Step 5 "GET /api/users WITHOUT token must be rejected"
try {
    Invoke-RestMethod -Uri "$base/api/users" | Out-Null
    Fail "server allowed an unauthenticated request!"
} catch {
    Ok "access denied ($($_.Exception.Response.StatusCode.value__))"
}

Step 6 "Login with a wrong password must be rejected"
try {
    Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType $json -Body '{"username":"viktoria","password":"wrongpassword"}' | Out-Null
    Fail "server accepted a wrong password!"
} catch {
    Ok "rejected ($($_.Exception.Response.StatusCode.value__))"
}

Step 7 "Register with a too-short password must be rejected"
try {
    Invoke-RestMethod -Uri "$base/api/auth/register" -Method Post -ContentType $json -Body '{"username":"shorty","displayName":"Test","password":"123"}' | Out-Null
    Fail "server accepted a 3-char password!"
} catch {
    Ok "validation works ($($_.Exception.Response.StatusCode.value__))"
}

Write-Host "`nBackend checks finished." -ForegroundColor Green
Write-Host "Next: open http://localhost:8080/h2-console and run  SELECT * FROM USERS;`n" -ForegroundColor Green
