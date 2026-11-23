<#
.SYNOPSIS
    STAR PLATFORM — Automated PostgreSQL Backup Script (STAR-DBD-001 Section 26)
.DESCRIPTION
    Creates a timestamped compressed PostgreSQL custom-format dump (.dump) and verifies
    that the archive table-of-contents is readable before reporting success.
#>
param(
    [string]$DatabaseName = "star_platform_db",
    [string]$Username = "postgres",
    [string]$OutputDir = ".\backups",
    [string]$PgBinDir = "C:\Program Files\PostgreSQL\18\bin"
)

$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null

$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$backupFile = Join-Path $OutputDir "${DatabaseName}_${timestamp}.dump"
$pgDump = Join-Path $PgBinDir "pg_dump.exe"
$pgRestore = Join-Path $PgBinDir "pg_restore.exe"

Write-Host "Starting PostgreSQL backup for '$DatabaseName' -> $backupFile"
& $pgDump -U $Username -F c -b -v -f $backupFile $DatabaseName

Write-Host "Verifying backup archive integrity via pg_restore --list..."
$toc = & $pgRestore --list $backupFile
if (-not $toc -or $toc.Count -eq 0) {
    throw "Backup verification failed: archive table of contents is empty."
}

$hash = (Get-FileHash $backupFile -Algorithm SHA256).Hash
Write-Host "Backup verified successfully!"
Write-Host "File:   $backupFile"
Write-Host "SHA256: $hash"
