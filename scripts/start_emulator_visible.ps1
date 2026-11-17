$workspace = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$env:ANDROID_SDK_ROOT = Join-Path $workspace '.toolchain\android-sdk'
$env:ANDROID_USER_HOME = Join-Path $workspace '.toolchain\android-user'
$env:ANDROID_AVD_HOME = Join-Path $env:ANDROID_USER_HOME 'avd'
$env:ANDROID_EMULATOR_HOME = $env:ANDROID_USER_HOME
$emulator = Join-Path $env:ANDROID_SDK_ROOT 'emulator\emulator.exe'
$log = Join-Path $workspace '.toolchain\visible-emulator-launch.log'
try {
    $process = Start-Process -FilePath $emulator -ArgumentList @('-avd', 'AgriShield_Test', '-no-snapshot', '-gpu', 'swiftshader_indirect', '-no-audio') -WorkingDirectory (Split-Path $emulator) -PassThru
    "session=$env:SESSIONNAME launched_pid=$($process.Id) time=$(Get-Date -Format o)" | Set-Content -LiteralPath $log
} catch {
    "session=$env:SESSIONNAME error=$_ time=$(Get-Date -Format o)" | Set-Content -LiteralPath $log
    throw
}
