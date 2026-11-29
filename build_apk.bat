@echo off
chcp 65001 >nul
echo ===================================================
echo   Đang đóng gói bản Release BadmintonVision AI...
echo ===================================================

for /f "delims=" %%i in ('powershell -NoProfile -Command "(Get-ChildItem \"$env:LOCALAPPDATA\Android\Jdk17\" -Filter javac.exe -Recurse | Select-Object -First 1).Directory.Parent.FullName"') do set "JAVA_HOME=%%i"
set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ANDROID_SDK_ROOT=%LOCALAPPDATA%\Android\Sdk"
set "PATH=%JAVA_HOME%\bin;%ANDROID_HOME%\platform-tools;%PATH%"

cd /d "%~dp0"
call .\gradlew.bat assembleRelease --no-daemon

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [LỖI] Quá trình biên dịch thất bại. Vui lòng kiểm tra thông báo lỗi phía trên.
    pause
    exit /b %ERRORLEVEL%
)

copy /Y "%~dp0app\build\outputs\apk\release\app-release.apk" "%~dp0BadmintonVisionAI.apk" >nul
copy /Y "%~dp0app\build\outputs\apk\release\app-release.apk" "%~dp0..\BadmintonVisionAI.apk" >nul

echo.
echo [THÀNH CÔNG] Đã xuất bản Release mới tại:
echo   %~dp0..\BadmintonVisionAI.apk
echo.
pause
