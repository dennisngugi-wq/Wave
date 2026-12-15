# WAVE setup for Windows. Run from the project folder (where pom.xml is).
# Installs and starts Docker, creates the config and database. Safe to run again.

$props = Join-Path $PSScriptRoot "src\main\resources\application.properties"

# 1. Install Docker Desktop if it is missing
$dockerDir = "$env:ProgramFiles\Docker\Docker"
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    if (Test-Path "$dockerDir\resources\bin\docker.exe") {
        $env:Path += ";$dockerDir\resources\bin"
    } else {
        Write-Host "Installing Docker Desktop (accept any prompts)..."
        winget install -e --id Docker.DockerDesktop --accept-source-agreements --accept-package-agreements
        if ($LASTEXITCODE -ne 0) {
            Write-Host "Install failed. Download Docker Desktop from https://www.docker.com/products/docker-desktop/" -ForegroundColor Red
            exit 1
        }
        Write-Host "Docker installed. RESTART the laptop, open Docker Desktop once, then run this script again." -ForegroundColor Yellow
        exit 0
    }
}

# 2. Start Docker Desktop and wait for it
docker info *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host "Starting Docker Desktop (accept its terms if asked)..."
    if (Test-Path "$dockerDir\Docker Desktop.exe") { Start-Process "$dockerDir\Docker Desktop.exe" }
    for ($i = 0; $i -lt 90; $i++) {
        Start-Sleep -Seconds 2
        docker info *> $null
        if ($LASTEXITCODE -eq 0) { break }
    }
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Docker is still not running. Open Docker Desktop, finish its setup, then run this again." -ForegroundColor Red
        exit 1
    }
}

# 3. Create application.properties on a fresh laptop
if (-not (Test-Path $props)) {
    do {
        $new = Read-Host "Choose a password (at least 8 letters or numbers, no symbols)"
    } until ($new -match '^[A-Za-z0-9]{8,}$')
    $key = [guid]::NewGuid().ToString("N")
    $config = @"
server.port=8081
spring.datasource.url=jdbc:mysql://127.0.0.1:3308/wave?allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=UTC
spring.datasource.username=root
spring.datasource.password=$new
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false
spring.jpa.open-in-view=true
spring.servlet.multipart.max-file-size=25MB
spring.servlet.multipart.max-request-size=25MB
app.project-documents.storage-path=
app.superadmin.username=superadmin
app.superadmin.fullname=WAVE Super Admin
app.superadmin.email=superadmin@digitaldividedata.com
app.superadmin.password=$new
app.users.start.password=$new
default.project.manager.fullname=Default Project Manager
default.project.manager.username=DddDefaultProjectManager
default.project.manager.email=default.pm@digitaldividedata.com
default.project.manager.startpassword=$new
default.supervisor.fullname=Default Supervisor
default.supervisor.username=DddDefaultSupervisor
default.supervisor.email=default.supervisor@digitaldividedata.com
default.supervisor.startpassword=$new
default.task.name=Project Down Time
wave.default.taskNames=Project Down Time
wave.default.subtaskNames=Company Down Time,Project Down Time
logging.file.name=logs/wave.log
app.remember-me.key=$key
server.servlet.session.timeout=30m
"@
    New-Item -ItemType Directory -Force -Path (Split-Path $props) | Out-Null
    [IO.File]::WriteAllText($props, $config)
}

$lines = [IO.File]::ReadAllLines($props)
$match = $lines | Where-Object { $_ -match '^spring\.datasource\.password=' } | Select-Object -First 1
$password = $match -replace '^spring\.datasource\.password=', ''
if (-not $password) {
    Write-Host "spring.datasource.password is empty in application.properties." -ForegroundColor Red
    exit 1
}

# Point document uploads at a Windows folder
$docs = "$($env:USERPROFILE -replace '\\','/')/wave-project-documents"
New-Item -ItemType Directory -Force -Path $docs | Out-Null
$lines = $lines -replace '^app\.project-documents\.storage-path=.*', "app.project-documents.storage-path=$docs"
[IO.File]::WriteAllLines($props, [string[]]$lines)

# Create the database container, or start it if it already exists
if (docker ps -a --filter "name=^wave-mysql$" --format "{{.Names}}") {
    docker start wave-mysql
} else {
    docker run -d --name wave-mysql --restart unless-stopped -p 127.0.0.1:3308:3306 -e "MYSQL_ROOT_PASSWORD=$password" -e MYSQL_DATABASE=wave -v wave-mysql-data:/var/lib/mysql mysql:8.4
}
if ($LASTEXITCODE -ne 0) {
    Write-Host "Could not start the database. See the Docker message above." -ForegroundColor Red
    exit 1
}

Write-Host "Waiting for MySQL (up to 3 minutes)..."
$env:MYSQL_PWD = $password
$ready = $false
for ($i = 0; $i -lt 90; $i++) {
    docker exec -e MYSQL_PWD wave-mysql mysql -h127.0.0.1 -uroot -e "USE wave" *> $null
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 2
}
Remove-Item Env:MYSQL_PWD

if ($ready) {
    Write-Host "Database is ready. Now run WaveApplication in IntelliJ and open http://localhost:8081" -ForegroundColor Green
} else {
    Write-Host "Could not log in to the database. Run 'docker logs wave-mysql' to see why." -ForegroundColor Red
    exit 1
}
