<#
.SYNOPSIS
Builds the native Windows desktop application (STAR PLATFORM.exe) with embedded
official STAR PLATFORM logo using JDK 21 jpackage, installs it to
%LOCALAPPDATA%\Programs\STAR PLATFORM, and registers it in Windows Start Menu / Search.
#>
param(
    [switch]$SkipInstall
)

$ErrorActionPreference = "Stop"

$desktopDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $desktopDir

# Locate JDK 21 with jpackage (required for JavaFX 21 runtime compatibility)
$candidateJdk21 = Join-Path $env:USERPROFILE ".jdks\ms-21.0.12.1"
if (Test-Path (Join-Path $candidateJdk21 "bin\jpackage.exe")) {
    $env:JAVA_HOME = $candidateJdk21
} elseif (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\jpackage.exe"))) {
    throw "JDK 21 jpackage.exe not found. Set JAVA_HOME to a JDK 21 installation."
}
$env:PATH = (Join-Path $env:JAVA_HOME "bin") + ";" + $env:PATH
$jpackageExe = Join-Path $env:JAVA_HOME "bin\jpackage.exe"
Write-Host "Using JDK: $env:JAVA_HOME ($(& $jpackageExe --version))"

# Locate Maven
$mvnCmd = (Get-Command mvn -ErrorAction SilentlyContinue).Source
if (-not $mvnCmd) {
    $ideaMvn = "C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2025.2.6.2\plugins\maven\lib\maven3\bin\mvn.cmd"
    if (Test-Path $ideaMvn) { $mvnCmd = $ideaMvn }
}
if (-not $mvnCmd) {
    throw "Maven (mvn) not found in PATH or IntelliJ installation."
}

$iconPath = Join-Path $desktopDir "src\main\resources\brand\star-platform-logo.ico"
if (-not (Test-Path $iconPath)) {
    throw "Official Windows icon not found: $iconPath"
}

Write-Host "[1/4] Packaging STAR PLATFORM Desktop JAR and runtime dependencies..."
& $mvnCmd clean package -DskipTests -B
if ($LASTEXITCODE -ne 0) {
    throw "Maven package failed with exit code $LASTEXITCODE"
}

$inputDir = Join-Path $desktopDir "target\jpackage-input"
$mainJarName = "star-platform-desktop-1.0.0-SNAPSHOT.jar"
Copy-Item (Join-Path $desktopDir "target\$mainJarName") (Join-Path $inputDir $mainJarName) -Force

$distDir = Join-Path $desktopDir "target\dist"
if (Test-Path $distDir) {
    Remove-Item $distDir -Recurse -Force
}
New-Item -ItemType Directory -Path $distDir -Force | Out-Null

Write-Host "[2/4] Building native Windows app (STAR PLATFORM.exe) with jpackage..."
& $jpackageExe `
    --type app-image `
    --name "STAR PLATFORM" `
    --app-version "1.0.0" `
    --vendor "STAR PLATFORM" `
    --description "STAR PLATFORM - Multi-School Management System" `
    --icon $iconPath `
    --input $inputDir `
    --main-jar $mainJarName `
    --main-class "com.starplatform.desktop.StarDesktopLauncher" `
    --dest $distDir
if ($LASTEXITCODE -ne 0) {
    throw "jpackage failed with exit code $LASTEXITCODE"
}

$builtAppDir = Join-Path $distDir "STAR PLATFORM"
$builtExe = Join-Path $builtAppDir "STAR PLATFORM.exe"
if (-not (Test-Path $builtExe)) {
    throw "Expected executable not found: $builtExe"
}
Write-Host "Built native executable: $builtExe"

if (-not $SkipInstall) {
    $installDir = Join-Path $env:LOCALAPPDATA "Programs\STAR PLATFORM"
    Write-Host "[3/4] Installing native Windows app to $installDir..."
    if (Test-Path $installDir) {
        Remove-Item $installDir -Recurse -Force
    }
    New-Item -ItemType Directory -Path (Split-Path -Parent $installDir) -Force | Out-Null
    Copy-Item $builtAppDir $installDir -Recurse -Force

    $installedExe = Join-Path $installDir "STAR PLATFORM.exe"
    $startMenuDir = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs"
    $shortcutPath = Join-Path $startMenuDir "STAR PLATFORM.lnk"
    $desktopShortcutPath = Join-Path ([Environment]::GetFolderPath("Desktop")) "STAR PLATFORM.lnk"

    Write-Host "[4/4] Registering Start Menu / Windows Search & Desktop shortcuts..."
    $wsh = New-Object -ComObject WScript.Shell
    foreach ($lnkPath in @($shortcutPath, $desktopShortcutPath)) {
        $sc = $wsh.CreateShortcut($lnkPath)
        $sc.TargetPath = $installedExe
        $sc.WorkingDirectory = $installDir
        $sc.IconLocation = "$installedExe,0"
        $sc.Description = "STAR PLATFORM — Learn • Manage • Excel"
        $sc.Save()
    }

    Write-Host ""
    Write-Host "STAR PLATFORM native Windows app installed!"
    Write-Host "  Executable:   $installedExe"
    Write-Host "  Start Search: $shortcutPath"
    Write-Host "  Desktop:      $desktopShortcutPath"
}
