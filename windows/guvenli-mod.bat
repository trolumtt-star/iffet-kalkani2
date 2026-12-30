@echo off
title Iffet Kalkani - Guvenli mod engeli
cd /d "%~dp0"
echo.
echo IFFET KALKANI - GUVENLI MOD ENGELI
echo Telefonu USB ile bagla. Hesap silinmez, veri silinmez.
echo.
echo %~dp0| find /i "rartemp" >nul
if not errorlevel 1 (
  echo DUR: Dosyayi zip'in icinden actin.
  echo Zip'e sag tikla, "Klasore cikart" de, sonra cikan klasordeki dosyayi ac.
  pause
  exit /b 1
)
if not exist "platform-tools\adb.exe" (
  echo Indirilenler klasorunde arac araniyor...
  powershell -NoProfile -Command "$z = Get-ChildItem '.', (Join-Path $env:USERPROFILE 'Downloads') -Filter 'platform-tools*.zip' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1; if ($z) { Expand-Archive -Force $z.FullName '.' }"
)
if not exist "platform-tools\adb.exe" (
  echo Google'in telefon araci indiriliyor...
  powershell -NoProfile -Command "try { [Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile 'pt.zip' -ErrorAction Stop; Expand-Archive -Force 'pt.zip' '.'; Remove-Item 'pt.zip' } catch { Write-Host $_.Exception.Message }"
)
if not exist "platform-tools\adb.exe" (
  echo.
  echo Arac indirilemedi. Tarayici simdi aciliyor, dosya oradan inecek.
  echo Indirme bitince bu dosyayi TEKRAR calistir, kendisi bulur.
  start "" "https://dl.google.com/android/repository/platform-tools-latest-windows.zip"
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
