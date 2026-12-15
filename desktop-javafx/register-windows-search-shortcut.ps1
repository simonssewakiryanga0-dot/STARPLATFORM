<#
.SYNOPSIS
Registers STAR PLATFORM Desktop in the Windows Start Menu & Windows Search bar
with the official multi-resolution STAR PLATFORM logo icon.
#>
$ErrorActionPreference = "Stop"

$desktopDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$launcherVbs = Join-Path $desktopDir "launch-star-desktop.vbs"
$iconPath = Join-Path $desktopDir "src\main\resources\brand\star-platform-logo.ico"

if (-not (Test-Path $launcherVbs)) {
    throw "Launcher not found: $launcherVbs"
}
if (-not (Test-Path $iconPath)) {
    throw "Icon file not found: $iconPath"
}

$startMenuPrograms = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs"
$shortcutPath = Join-Path $startMenuPrograms "STAR PLATFORM.lnk"

$wsh = New-Object -ComObject WScript.Shell
$shortcut = $wsh.CreateShortcut($shortcutPath)
$shortcut.TargetPath = "wscript.exe"
$shortcut.Arguments = "`"$launcherVbs`""
$shortcut.WorkingDirectory = $desktopDir
$shortcut.IconLocation = "$iconPath,0"
$shortcut.Description = "STAR PLATFORM — Learn • Manage • Excel (Desktop)"
$shortcut.Save()

Write-Host "Registered Windows Search / Start Menu shortcut:"
Write-Host "  Shortcut: $shortcutPath"
Write-Host "  Icon:     $iconPath"
