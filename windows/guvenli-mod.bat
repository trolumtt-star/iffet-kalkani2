@echo off
title Iffet Kalkani - Guvenli mod engeli
cd /d "%~dp0"
echo.
echo IFFET KALKANI - GUVENLI MOD ENGELI
echo Telefonu USB ile bagla. Hesap silinmez, veri silinmez.
echo.
if not exist "platform-tools\adb.exe" (
  echo Google'in telefon araci indiriliyor...
  powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile 'pt.zip'; Expand-Archive -Force 'pt.zip' '.'; Remove-Item 'pt.zip'"
)
if not exist "platform-tools\adb.exe" (
  echo HATA: Arac indirilemedi. Interneti kontrol et.
  pause
  exit /b 1
)
set ADB=platform-tools\adb.exe
echo Telefonda "USB hata ayiklamaya izin ver" cikarsa IZIN VER'e bas.
%ADB% wait-for-device
%ADB% shell pm grant com.iffet.kalkan android.permission.WRITE_SECURE_SETTINGS
if errorlevel 1 (
  echo.
  echo OLMADI. Ustteki hatanin ekran goruntusunu at.
  echo Gelistirici seceneklerinde "Izin izlemeyi devre disi birak" acik mi kontrol et.
) else (
  echo.
  echo TAMAM. Telefonda Iffet Kalkani'ni ac ve kilitli oldugundan emin ol.
)
%ADB% kill-server
pause
