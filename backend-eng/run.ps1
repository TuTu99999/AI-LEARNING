param([switch]$Build)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$jdkCandidates = @($env:JAVA_HOME, 'E:\Android Studio\jbr', "$env:ProgramFiles\Android\Android Studio\jbr")
$java = $null
foreach ($candidate in $jdkCandidates) {
    if ($candidate -and (Test-Path (Join-Path $candidate 'bin\java.exe'))) {
        $version = & (Join-Path $candidate 'bin\java.exe') --version | Out-String
        if ($version -match '^(openjdk|java) (17|21)\.') {
            $env:JAVA_HOME = $candidate
            $java = Join-Path $candidate 'bin\java.exe'
            break
        }
    }
}
if (!$java) { throw 'Set JAVA_HOME to a JDK 17 or 21 installation.' }
if (!(Test-Path '.env.backend')) { throw 'Create .env.backend with your database and provider settings first.' }

& docker compose up -d redis
if ($LASTEXITCODE -ne 0) { throw 'Open Docker Desktop, wait until it is ready, then run this command again.' }

$jar = Join-Path $PSScriptRoot 'target\Elearning-0.0.1-SNAPSHOT.jar'
if ($Build -or !(Test-Path $jar)) {
    $localMaven = Join-Path $PSScriptRoot '..\.tools\apache-maven-3.9.9\bin\mvn.cmd'
    $maven = if (Test-Path $localMaven) { $localMaven } else { 'mvn.cmd' }
    $env:MAVEN_OPTS = '-Xmx384m -XX:+UseSerialGC -XX:ActiveProcessorCount=2'
    $buildArguments = @('-DskipTests', 'package', '-B', '-ntp')
    $existingCache = Join-Path $PSScriptRoot '..\easyenglish-backend\.m2-cache'
    if (Test-Path $existingCache) { $buildArguments = @("-Dmaven.repo.local=$existingCache") + $buildArguments }
    & $maven @buildArguments
    if ($LASTEXITCODE -ne 0) { throw 'Backend build failed. Check the errors above.' }
}
& $java '-Xms64m' '-Xmx384m' '-XX:+UseSerialGC' '-XX:ActiveProcessorCount=2' '-jar' $jar
exit $LASTEXITCODE
