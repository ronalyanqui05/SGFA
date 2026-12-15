# Dot-source este script antes de invocar mvnw.cmd/jpackage/jlink/jar:
#   . .\dev-tools\env.ps1
# Fija JAVA_HOME/PATH solo para la sesion actual de PowerShell, sin tocar
# el entorno global del sistema (que no tiene JAVA_HOME seteado).

$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

Write-Output "JAVA_HOME = $env:JAVA_HOME"
