<#
.SYNOPSIS
    STAR PLATFORM — Controlled PostgreSQL Restoration & Drill Script (STAR-DBD-001 Sec 26.3)
.DESCRIPTION
    Restores a verified .dump archive into a target database (recommended: test into a
    staging/drill database first before touching production).
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile,
    [string]$TargetDatabase = "star_platform_restore_drill",
    [string]$Username = "postgres",
    [string]$PgBinDir = "C:\Program Files\PostgreSQL\18\bin"
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $BackupFile)) {
    throw "Backup file not found: $BackupFile"
}

$psql = Join-Path $PgBinDir "psql.exe"
$pgRestore = Join-Path $PgBinDir "pg_restore.exe"

Write-Host "Preparing target database '$TargetDatabase'..."
& $psql -U $Username -d postgres -c "DROP DATABASE IF EXISTS $TargetDatabase;"
& $psql -U $Username -d postgres -c "CREATE DATABASE $TargetDatabase OWNER star_migrator ENCODING 'UTF8';"

Write-Host "Restoring archive $BackupFile into '$TargetDatabase'..."
& $pgRestore -U $Username -d $TargetDatabase --no-owner --role=star_migrator -v $BackupFile

Write-Host "Restoration drill completed successfully into '$TargetDatabase'!"
