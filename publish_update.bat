@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion

echo ==============================================================
echo   CÔNG CỤ PHÁT HÀNH CẬP NHẬT TỰ ĐỘNG (OTA) - BADMINTONVISION AI
echo ==============================================================
echo.

cd /d "%~dp0"

:: 1. Kiểm tra kho GitHub đã cấu hình trong gradle.properties chưa
for /f "tokens=2 delims==" %%a in ('findstr /B "OTA_GITHUB_REPO=" gradle.properties') do set "CURRENT_REPO=%%a"

if "!CURRENT_REPO!"=="" (
    echo [BƯỚC 1 LẦN ĐẦU] Nhập tên kho GitHub của bạn ^(ví dụ: baokhuong/BadmintonVisionAI^)
    echo ^(Hãy tạo sẵn 1 repository Public trống tên BadmintonVisionAI trên github.com^)
    set /p "INPUT_REPO=Nhập username/BadmintonVisionAI: "
    if "!INPUT_REPO!"=="" (
        echo Bạn chưa nhập kho GitHub. Hủy thao tác.
        pause
        exit /b 1
    )
    powershell -NoProfile -Command "(Get-Content gradle.properties) -replace '^OTA_GITHUB_REPO=.*', 'OTA_GITHUB_REPO=!INPUT_REPO!' | Set-Content gradle.properties -Encoding UTF8"
    set "CURRENT_REPO=!INPUT_REPO!"
)

echo Kho phát hành OTA hiện tại: !CURRENT_REPO!
echo.
set /p "NEW_VER=Nhập số phiên bản mới (ví dụ 1.1.0): "
if "!NEW_VER!"=="" (
    echo Bạn chưa nhập số phiên bản. Hủy thao tác.
    pause
    exit /b 1
)

set /p "NOTES=Nhập ghi chú cập nhật ngắn (ví dụ: Tối ưu bắt cầu): "
if "!NOTES!"=="" set "NOTES=Bản cập nhật v!NEW_VER!"

echo.
echo [1/3] Đang nâng cấp versionCode và versionName lên !NEW_VER!...
powershell -NoProfile -Command "$c = Get-Content 'app\build.gradle.kts' -Raw; $c = [regex]::Replace($c, 'versionCode\s*=\s*(\d+)', { param($m) 'versionCode = ' + ([int]$m.Groups[1].Value + 1) }); $c = $c -replace 'versionName\s*=\s*\".*?\"', 'versionName = \"!NEW_VER!\"'; Set-Content 'app\build.gradle.kts' $c -Encoding UTF8"

echo [2/3] Đang đóng gói bản APK có chữ ký số cố định trên máy...
for /f "delims=" %%i in ('powershell -NoProfile -Command "(Get-ChildItem \"$env:LOCALAPPDATA\Android\Jdk17\" -Filter javac.exe -Recurse | Select-Object -First 1).Directory.Parent.FullName"') do set "JAVA_HOME=%%i"
set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ANDROID_SDK_ROOT=%LOCALAPPDATA%\Android\Sdk"
set "PATH=%JAVA_HOME%\bin;%ANDROID_HOME%\platform-tools;%PATH%"

call .\gradlew.bat assembleRelease --no-daemon
if %ERRORLEVEL% NEQ 0 (
    echo [LỖI] Biên dịch APK thất bại!
    pause
    exit /b 1
)

copy /Y "app\build\outputs\apk\release\app-release.apk" "BadmintonVisionAI.apk" >nul
copy /Y "app\build\outputs\apk\release\app-release.apk" "..\BadmintonVisionAI.apk" >nul

echo [3/3] Đang đẩy mã nguồn và tag v!NEW_VER! lên GitHub để phát hành OTA...
if not exist ".git" (
    git init
    git branch -M main
)
git config user.name >nul 2>&1 || git config user.name "BadmintonVision Developer"
git config user.email >nul 2>&1 || git config user.email "dev@badmintonvision.local"

git remote get-url origin >nul 2>&1
if %ERRORLEVEL% NEQ 0 (
    git remote add origin "https://github.com/!CURRENT_REPO!.git"
) else (
    git remote set-url origin "https://github.com/!CURRENT_REPO!.git"
)

git add -A
git commit -m "Release v!NEW_VER!: !NOTES!"
git tag -f "v!NEW_VER!"
git push -u origin main
git push -f origin "v!NEW_VER!"

echo.
echo ==============================================================
echo [HOÀN TẤT] Đã đẩy bản v!NEW_VER! lên GitHub (!CURRENT_REPO!)!
echo - GitHub Actions sẽ tự động gắn file APK vào mục Releases sau ~2 phút.
echo - Mọi điện thoại đang cài app bấm "Tuỳ chọn -> Kiểm tra cập nhật" sẽ tự tải v!NEW_VER!!
echo - File APK cục bộ cũng đã xuất sẵn tại: ..\BadmintonVisionAI.apk
echo ==============================================================
pause
