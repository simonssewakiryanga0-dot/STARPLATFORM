<#
.SYNOPSIS
End-to-end Option A Production Staging Smoke Test for STAR PLATFORM.
Verifies Nginx reverse proxy, security headers, PostgreSQL 16 Forced RLS,
Super Admin login, School A/B creation, strict cross-school tenant isolation,
Parent & Student portals, and optional container restart persistence.

.EXAMPLE
.\scripts\smoke-test-staging.ps1 -SuperAdminEmail "superadmin@starplatform.ug" -SuperAdminPassword "YourPassword123!"

.EXAMPLE
.\scripts\smoke-test-staging.ps1 -SuperAdminEmail "superadmin@starplatform.ug" -SuperAdminPassword "YourPassword123!" -VerifyRestartPersistence
#>
param(
    [string]$BaseUrl = "http://localhost:5500",
    [string]$SuperAdminEmail = "superadmin@starplatform.ug",
    [Parameter(Mandatory = $true)]
    [string]$SuperAdminPassword,
    [switch]$SkipDockerChecks,
    [switch]$VerifyRestartPersistence
)

$ErrorActionPreference = "Stop"
$apiBase = "$($BaseUrl.TrimEnd('/'))/api/v1"
$runTag = (Get-Date -Format "HHmmss")

function Invoke-StarApi {
    param(
        [string]$Method,
        [string]$Path,
        [string]$Token = "",
        [object]$Body = $null,
        [switch]$AllowError
    )
    $headers = @{ "Accept" = "application/json" }
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $uri = "$apiBase$Path"
    $params = @{
        Uri             = $uri
        Method          = $Method
        Headers         = $headers
        UseBasicParsing = $true
        TimeoutSec      = 20
    }
    if ($null -ne $Body) {
        $params["ContentType"] = "application/json; charset=utf-8"
        $params["Body"] = ($Body | ConvertTo-Json -Depth 10 -Compress)
    }
    try {
        $resp = Invoke-WebRequest @params
        $json = $null
        if ($resp.Content) {
            try { $json = $resp.Content | ConvertFrom-Json } catch {}
        }
        return @{ StatusCode = [int]$resp.StatusCode; Json = $json; Raw = $resp.Content; Headers = $resp.Headers }
    } catch {
        $statusCode = 0
        $rawErr = ""
        if ($_.Exception.Response) {
            $statusCode = [int]$_.Exception.Response.StatusCode
            try {
                $reader = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
                $rawErr = $reader.ReadToEnd()
                $reader.Dispose()
            } catch {}
        }
        if ($AllowError) {
            return @{ StatusCode = $statusCode; Json = $null; Raw = $rawErr; Headers = @{} }
        }
        throw "API $Method $uri failed (HTTP $statusCode): $rawErr $($_.Exception.Message)"
    }
}

function Assert-True {
    param([bool]$Condition, [string]$Message)
    if (-not $Condition) { throw "ASSERTION FAILED: $Message" }
    Write-Host "  [PASS] $Message" -ForegroundColor Green
}

Write-Host "=================================================================="
Write-Host " STAR PLATFORM — Option A Production Staging Smoke Test ($runTag)"
Write-Host " Target: $BaseUrl (API: $apiBase)"
Write-Host "=================================================================="

# 1. Health & Nginx Reverse Proxy / Security Headers
Write-Host "`n[1/8] Checking Health & Reverse Proxy..."
$health = Invoke-StarApi -Method "GET" -Path "/health"
Assert-True ($health.StatusCode -eq 200 -and $health.Json.success -eq $true) "GET /api/v1/health returns HTTP 200 (UP)"

if (-not $SkipDockerChecks) {
    $webResp = Invoke-WebRequest -Uri "$BaseUrl/" -UseBasicParsing -TimeoutSec 10
    Assert-True ($webResp.StatusCode -eq 200) "Nginx serves frontend-web on / (HTTP 200)"
    Assert-True ($webResp.Headers["X-Content-Type-Options"] -eq "nosniff") "Nginx sets X-Content-Type-Options: nosniff"
    Assert-True ($webResp.Headers["X-Frame-Options"] -eq "DENY") "Nginx sets X-Frame-Options: DENY"

    $rtCfg = Invoke-WebRequest -Uri "$BaseUrl/js/runtime-config.js" -UseBasicParsing -TimeoutSec 10
    Assert-True ($rtCfg.Content -match "/api/v1") "Nginx serves same-origin /js/runtime-config.js -> /api/v1"

    $ngHealth = Invoke-WebRequest -Uri "$BaseUrl/nginx-health" -UseBasicParsing -TimeoutSec 10
    Assert-True ($ngHealth.StatusCode -eq 200 -and $ngHealth.Content.Trim() -eq "OK") "Nginx /nginx-health returns OK"

    Write-Host "`n[2/8] Verifying PostgreSQL 16 Forced RLS & Least-Privilege Roles..."
    $roleCheck = docker compose exec -T postgres psql -U postgres -d star_platform_db -tAc "SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'star_app';"
    Assert-True ($roleCheck.Trim() -eq "f|f") "PostgreSQL star_app is NOSUPERUSER and NOBYPASSRLS ($($roleCheck.Trim()))"

    $rlsCheck = docker compose exec -T postgres psql -U postgres -d star_platform_db -tAc "SELECT count(*) FROM pg_class WHERE relname IN ('students','student_invoices','student_payments','parent_student_links') AND relrowsecurity = true AND relforcerowsecurity = true;"
    Assert-True ([int]$rlsCheck.Trim() -eq 4) "Forced RLS enabled on core tenant tables ($($rlsCheck.Trim())/4)"

    $flywayVer = docker compose exec -T postgres psql -U postgres -d star_platform_db -tAc "SELECT max(version::int) FROM flyway_schema_history WHERE success = true;"
    Assert-True ([int]$flywayVer.Trim() -ge 18) "Flyway migrations cleanly applied through v$($flywayVer.Trim())"
} else {
    Write-Host "  [SKIP] Docker/Nginx/psql container checks skipped (-SkipDockerChecks)."
}

# 3. Super Admin Login
Write-Host "`n[3/8] Logging in as Super Admin ($SuperAdminEmail)..."
$saLogin = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{
    identifier = $SuperAdminEmail
    password   = $SuperAdminPassword
    clientType = "WEB"
}
$saToken = $saLogin.Json.data.accessToken
Assert-True ([bool]$saToken -and $saLogin.Json.data.user.superAdmin -eq $true) "Super Admin login succeeded"

# 4. Create School A and School B
Write-Host "`n[4/8] Creating School A and School B..."
$codeA = "STGA$runTag"
$codeB = "STGB$runTag"
$adminAEmail = "admin.a.$runTag@staging.star.ug"
$adminBEmail = "admin.b.$runTag@staging.star.ug"
$adminPass = "StageAdmin#2026!"

$schoolA = Invoke-StarApi -Method "POST" -Path "/super-admin/institutions" -Token $saToken -Body @{
    institutionCode  = $codeA
    institutionName  = "Staging Alpha Academy $runTag"
    institutionType  = "SECONDARY"
    email            = "info.$codeA@staging.star.ug"
    phoneNumber      = "+256772100001"
    district         = "Kampala"
    countryCode      = "UG"
    motto            = "Excellence in Staging A"
    adminFirstName   = "Alice"
    adminLastName    = "Alpha"
    adminEmail       = $adminAEmail
    adminPhone       = "+256772100011"
    adminPassword    = $adminPass
}
$schoolAId = $schoolA.Json.data.id
Assert-True ([bool]$schoolAId) "Created School A ($codeA, id=$schoolAId)"

$schoolB = Invoke-StarApi -Method "POST" -Path "/super-admin/institutions" -Token $saToken -Body @{
    institutionCode  = $codeB
    institutionName  = "Staging Beta College $runTag"
    institutionType  = "SECONDARY"
    email            = "info.$codeB@staging.star.ug"
    phoneNumber      = "+256772200002"
    district         = "Wakiso"
    countryCode      = "UG"
    motto            = "Excellence in Staging B"
    adminFirstName   = "Bob"
    adminLastName    = "Beta"
    adminEmail       = $adminBEmail
    adminPhone       = "+256772200022"
    adminPassword    = $adminPass
}
$schoolBId = $schoolB.Json.data.id
Assert-True ([bool]$schoolBId) "Created School B ($codeB, id=$schoolBId)"

# 5. School A Admin: Create Student, Student Login, Parent Login, and UGX Invoice
Write-Host "`n[5/8] School A Admin: Creating Student, Student Portal, Parent Portal, and Invoice..."
$aLogin = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{
    identifier = $adminAEmail
    password   = $adminPass
    clientType = "WEB"
}
$tokenA = $aLogin.Json.data.accessToken
Assert-True ([bool]$tokenA) "School A Admin login succeeded"

$studentResp = Invoke-StarApi -Method "POST" -Path "/students" -Token $tokenA -Body @{
    firstName    = "Grace"
    lastName     = "Nankinga$runTag"
    gender       = "FEMALE"
    guardianName = "Sarah Nankinga"
}
$studentAId = $studentResp.Json.data.id
$studentAdmNo = $studentResp.Json.data.admissionNumber
Assert-True ([bool]$studentAId) "School A created student ($studentAdmNo, id=$studentAId)"

$stuPortalPass = "StudentPass#2026!"
$stuPortal = Invoke-StarApi -Method "POST" -Path "/students/$studentAId/portal-account" -Token $tokenA -Body @{
    temporaryPassword = $stuPortalPass
}
$stuUsername = $stuPortal.Json.data.username
Assert-True ([bool]$stuUsername) "School A provisioned Student portal login ($stuUsername)"

$parentEmail = "parent.a.$runTag@staging.star.ug"
$parentPass = "ParentPass#2026!"
$parLink = Invoke-StarApi -Method "POST" -Path "/students/$studentAId/parents" -Token $tokenA -Body @{
    fullName          = "Sarah Nankinga"
    email             = $parentEmail
    phoneNumber       = "+256772333444"
    relationship      = "MOTHER"
    primaryGuardian   = $true
    temporaryPassword = $parentPass
}
Assert-True ([bool]$parLink.Json.data.linkId) "School A provisioned & linked Parent portal login ($parentEmail)"

$invResp = Invoke-StarApi -Method "POST" -Path "/finance/invoices" -Token $tokenA -Body @{
    studentId   = $studentAId
    feeCategory = "Term 1 Tuition"
    totalAmount = 650000
    dueDate     = (Get-Date).AddDays(30).ToString("yyyy-MM-dd")
}
$invoiceAId = $invResp.Json.data.id
Assert-True ([bool]$invoiceAId) "School A created UGX 650,000 invoice ($($invResp.Json.data.invoiceNumber))"

# 6. School B Admin: Strict Cross-Tenant RLS Verification
Write-Host "`n[6/8] School B Admin: Verifying Cross-School Isolation (Forced RLS)..."
$bLogin = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{
    identifier = $adminBEmail
    password   = $adminPass
    clientType = "WEB"
}
$tokenB = $bLogin.Json.data.accessToken
Assert-True ([bool]$tokenB) "School B Admin login succeeded"

$bStudents = Invoke-StarApi -Method "GET" -Path "/students?size=50" -Token $tokenB
$bItems = if ($bStudents.Json.data.items) { @($bStudents.Json.data.items) } else { @() }
$leakedStudent = $bItems | Where-Object { $_.id -eq $studentAId }
Assert-True ($null -eq $leakedStudent -or $leakedStudent.Count -eq 0) "School B student directory does NOT see School A student"

$bDirectStudent = Invoke-StarApi -Method "GET" -Path "/students/$studentAId" -Token $tokenB -AllowError
Assert-True ($bDirectStudent.StatusCode -in @(403, 404)) "School B direct GET on School A student blocked (HTTP $($bDirectStudent.StatusCode))"

$bInvoices = Invoke-StarApi -Method "GET" -Path "/finance/invoices" -Token $tokenB
$bInvItems = if ($bInvoices.Json.data) { @($bInvoices.Json.data) } else { @() }
$leakedInv = $bInvItems | Where-Object { $_.id -eq $invoiceAId }
Assert-True ($null -eq $leakedInv -or $leakedInv.Count -eq 0) "School B invoices list does NOT see School A invoice"

# 7. Parent Portal & Student Portal Login Verification
Write-Host "`n[7/8] Verifying Parent Portal & Student Portal Logins..."
$parLogin = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{
    identifier = $parentEmail
    password   = $parentPass
    clientType = "WEB"
}
$parToken = $parLogin.Json.data.accessToken
Assert-True ([bool]$parToken) "Parent login succeeded ($parentEmail)"

$parOverview = Invoke-StarApi -Method "GET" -Path "/portal/parent/me" -Token $parToken
$linkedCount = @($parOverview.Json.data.children).Count
Assert-True ($linkedCount -eq 1 -and [decimal]$parOverview.Json.data.finance.totalBalance -eq 650000) "Parent Portal sees 1 linked child and UGX 650,000 fee balance"

$stuLogin = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{
    identifier = $stuUsername
    password   = $stuPortalPass
    clientType = "WEB"
}
$stuToken = $stuLogin.Json.data.accessToken
Assert-True ([bool]$stuToken) "Student login succeeded ($stuUsername)"

$stuOverview = Invoke-StarApi -Method "GET" -Path "/portal/student/me" -Token $stuToken
Assert-True ($stuOverview.Json.data.student.admissionNumber -eq $studentAdmNo -and [decimal]$stuOverview.Json.data.finance.totalBalance -eq 650000) "Student Portal sees own record ($studentAdmNo) and UGX 650,000 balance"

# 8. Optional Container Restart Persistence Verification
Write-Host "`n[8/8] Restart Persistence & Log Check..."
if ($VerifyRestartPersistence -and -not $SkipDockerChecks) {
    Write-Host "  Restarting Docker Compose stack..."
    docker compose restart
    Start-Sleep -Seconds 15
    $ready = $false
    for ($i = 0; $i -lt 20; $i++) {
        $h = Invoke-StarApi -Method "GET" -Path "/health" -AllowError
        if ($h.StatusCode -eq 200) { $ready = $true; break }
        Start-Sleep -Seconds 3
    }
    Assert-True $ready "Stack recovered healthy after docker compose restart"

    $aLogin2 = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{ identifier = $adminAEmail; password = $adminPass; clientType = "WEB" }
    $checkStu = Invoke-StarApi -Method "GET" -Path "/students/$studentAId" -Token $aLogin2.Json.data.accessToken
    Assert-True ($checkStu.Json.data.id -eq $studentAId) "School A student persisted across container restart"

    $parLogin2 = Invoke-StarApi -Method "POST" -Path "/auth/login" -Body @{ identifier = $parentEmail; password = $parentPass; clientType = "WEB" }
    $parOverview2 = Invoke-StarApi -Method "GET" -Path "/portal/parent/me" -Token $parLogin2.Json.data.accessToken
    Assert-True ([decimal]$parOverview2.Json.data.finance.totalBalance -eq 650000) "Parent linked child & UGX invoice persisted across container restart"
} else {
    Write-Host "  [INFO] Pass -VerifyRestartPersistence when running against Docker to automate restart check."
}

Write-Host "`n=================================================================="
Write-Host " ALL OPTION A SMOKE TESTS PASSED!" -ForegroundColor Green
Write-Host "=================================================================="
