# İffet Kalkanı - Windows
# Kurulum: kur.bat (yönetici olarak açar). Kaldırmak: kaldir.bat (30 dk bekleme), vazgeçmek: vazgec.bat
param([ValidateSet('Install','Apply','RequestRemove','CancelRemove')][string]$Mode = 'Apply')

$ErrorActionPreference = 'SilentlyContinue'
$Dir      = Join-Path $env:ProgramData 'IffetKalkani'
$Self     = Join-Path $Dir 'kalkan.ps1'
$ReqFile  = Join-Path $Dir 'kaldirma-istegi.txt'
$FfFlag   = Join-Path $Dir 'firefox-policies-bizim.txt'
$Hosts    = Join-Path $env:SystemRoot 'System32\drivers\etc\hosts'
$Begin    = '# >>> IffetKalkani BASLANGIC'
$End      = '# <<< IffetKalkani BITIS'
$RulesUrl = 'https://raw.githubusercontent.com/trolumtt-star/iffet-kalkani2/main/rules.json'
$WaitMin  = 30
$Watcher  = Join-Path $Dir 'izleyici.ps1'
$StartVbs = Join-Path $env:ProgramData 'Microsoft\Windows\Start Menu\Programs\StartUp\IffetKalkani.vbs'

function Ensure-Watcher {
  # Her kullanıcı oturum açınca sekme adı izleyicisi gizlice başlasın
  if (-not (Test-Path $Watcher)) { return }
  $vbs = 'CreateObject("WScript.Shell").Run "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File ""' + $Watcher + '""", 0, False'
  if (-not (Test-Path $StartVbs) -or (Get-Content $StartVbs -Raw) -notmatch 'izleyici') {
    Set-Content -Path $StartVbs -Value $vbs -Encoding ASCII
  }
}

# --- Engel listesi (telefondaki ile aynı) ---
$Builtin = @(
  'pornhub.com','xvideos.com','xnxx.com','xhamster.com','redtube.com','youporn.com','spankbang.com',
  'onlyfans.com','chaturbate.com','stripchat.com','eporner.com','tube8.com','brazzers.com','txxx.com',
  'hqporner.com','motherless.com','rule34.xxx','nhentai.net','beeg.com','youjizz.com','tnaflix.com',
  'cam4.com','bongacams.com','livejasmin.com','erome.com','fapello.com','porntrex.com','hanime.tv',
  'e-hentai.org','fansly.com','manyvids.com','sxyprn.com','thothub.to','hentaihaven.xxx',
  'xhamsterlive.com','xvideos2.com','xnxx.tv','pornone.com','porn.com','youporngay.com','missav.com',
  'jable.tv','javhd.com','javlibrary.com','sex.com','4tube.com','fuq.com','hclips.com','vporn.com',
  # Reddit, X, Telegram
  'reddit.com','redd.it','redditmedia.com','redgifs.com','old.reddit.com',
  'x.com','twitter.com','t.co','twimg.com','mobile.twitter.com',
  'telegram.org','web.telegram.org','t.me','telegram.me',
  'omegle.com','ome.tv','chatrandom.com','coomer.su','kemono.su','tumblr.com',
  # Daha fazla +18 site
  'xnxx.com','xvideos.es','xhamster.desi','xhamster2.com','xhamster3.com','pornhub.org','pornhubpremium.com',
  'thumbzilla.com','tube8.es','youporn.es','pornmd.com','porndig.com','pornhd.com','porntube.com','pornerbros.com',
  'drtuber.com','nuvid.com','sunporno.com','gotporn.com','fux.com','xxxbunker.com','iceporn.com','pornoxo.com',
  'ixxx.com','3movs.com','hdzog.com','upornia.com','vjav.com','hotmovs.com','tubepornclassic.com','shameless.com',
  'xfreehd.com','pornzog.com','anysex.com','perfectgirls.net','pornhat.com','okxxx1.com','yespornplease.com',
  'daftsex.com','paradisehill.cc','noodlemagazine.com','sxyprn.net','porngo.com','pornwhite.com','faphouse.com',
  'camsoda.com','myfreecams.com','flirt4free.com','streamate.com','imlive.com','xlovecam.com','camwhores.tv',
  'hentaimama.io','hentaicity.com','hentai.tv','hentaigasm.com','hanime1.me','simply-hentai.com','gelbooru.com',
  'danbooru.donmai.us','rule34.paheal.net','e621.net','f95zone.to','nutaku.net','literotica.com','ifsa.vip',
  'turkifsa.com','ifsalar.net','sikis.com','pornoizle.com','pornoizlesene.com','turkporno.com','sikisvideo.net'
)

function Is-Admin {
  $id = [Security.Principal.WindowsIdentity]::GetCurrent()
  (New-Object Security.Principal.WindowsPrincipal($id)).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Get-Domains {
  $list = New-Object System.Collections.Generic.List[string]
  $Builtin | ForEach-Object { $list.Add($_) }
  # Uzak liste (telefonla aynı rules.json): sadece EKLER
  $cache = Join-Path $Dir 'rules-cache.json'
  try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $json = (Invoke-WebRequest -UseBasicParsing -Uri $RulesUrl -TimeoutSec 15).Content
    if ($json) { [IO.File]::WriteAllText($cache, $json) }
  } catch {}
  if (Test-Path $cache) {
    try {
      $r = Get-Content $cache -Raw | ConvertFrom-Json
      if ($r.domains) { $r.domains.PSObject.Properties | ForEach-Object { $list.Add($_.Name) } }
    } catch {}
  }
  $list | ForEach-Object { $_.Trim().ToLower() } | Where-Object { $_ -match '^[a-z0-9.-]+\.[a-z]+$' } | Sort-Object -Unique
}

# --- hosts dosyası: bilgisayarın tamamında bu siteler açılmaz ---
function Set-HostsBlock($domains) {
  $content = if (Test-Path $Hosts) { [IO.File]::ReadAllText($Hosts) } else { '' }
  $pattern = [regex]::Escape($Begin) + '[\s\S]*?' + [regex]::Escape($End) + '\r?\n?'
  $content = [regex]::Replace($content, $pattern, '')
  if ($domains) {
    $lines = New-Object System.Collections.Generic.List[string]
    $lines.Add($Begin)
    foreach ($d in $domains) {
      foreach ($h in @($d, "www.$d", "m.$d")) { $lines.Add("0.0.0.0 $h") }
    }
    $lines.Add($End)
    if ($content.Length -gt 0 -and -not $content.EndsWith("`n")) { $content += "`r`n" }
    $content += ($lines -join "`r`n") + "`r`n"
  }
  attrib -r $Hosts 2>$null | Out-Null
  [IO.File]::WriteAllText($Hosts, $content, [Text.Encoding]::ASCII)
  ipconfig /flushdns | Out-Null
}

# --- Tarayıcı kuralları: gizli sekme kapalı, güvenli arama zorunlu, siteler engelli ---
$ChromiumKeys = @(
  'HKLM:\SOFTWARE\Policies\Google\Chrome',
  'HKLM:\SOFTWARE\Policies\Microsoft\Edge',
  'HKLM:\SOFTWARE\Policies\BraveSoftware\Brave',
  'HKLM:\SOFTWARE\Policies\Yandex\YandexBrowser',
  'HKLM:\SOFTWARE\Policies\Vivaldi'
)
$PolicyDwords = @{
  'IncognitoModeAvailability' = 1   # gizli sekme kapalı (Chrome/Brave/Vivaldi/Yandex)
  'InPrivateModeAvailability' = 1   # InPrivate kapalı (Edge)
  'BrowserGuestModeEnabled'   = 0   # misafir modu kapalı
  'ForceGoogleSafeSearch'     = 1   # Google güvenli arama zorunlu
  'ForceBingSafeSearch'       = 2   # Bing sıkı güvenli arama (Edge)
  'TorDisabled'               = 1   # Brave Tor penceresi kapalı
}

function Set-BrowserPolicies($domains) {
  foreach ($k in $ChromiumKeys) {
    New-Item -Path $k -Force | Out-Null
    foreach ($name in $PolicyDwords.Keys) {
      New-ItemProperty -Path $k -Name $name -Value $PolicyDwords[$name] -PropertyType DWord -Force | Out-Null
    }
    New-ItemProperty -Path $k -Name 'DnsOverHttpsMode' -Value 'off' -PropertyType String -Force | Out-Null
    $bl = "$k\URLBlocklist"
    Remove-Item -Path $bl -Recurse -Force
    New-Item -Path $bl -Force | Out-Null
    $i = 1
    foreach ($d in $domains) { New-ItemProperty -Path $bl -Name "$i" -Value $d -PropertyType String -Force | Out-Null; $i++ }
  }
  # Firefox
  foreach ($ff in @("$env:ProgramFiles\Mozilla Firefox", "${env:ProgramFiles(x86)}\Mozilla Firefox")) {
    if (Test-Path $ff) {
      $dist = Join-Path $ff 'distribution'
      New-Item -ItemType Directory -Path $dist -Force | Out-Null
      $pf = Join-Path $dist 'policies.json'
      if ((Test-Path $pf) -and -not (Test-Path $FfFlag)) { continue } # başka bir program koymuşsa dokunma
      $block = @($domains | ForEach-Object { "*://*.$_/*"; "*://$_/*" })
      $pol = @{ policies = @{
        DisablePrivateBrowsing = $true
        DNSOverHTTPS = @{ Enabled = $false; Locked = $true }
        WebsiteFilter = @{ Block = $block }
      } }
      [IO.File]::WriteAllText($pf, ($pol | ConvertTo-Json -Depth 6), (New-Object Text.UTF8Encoding($false)))
      Set-Content -Path $FfFlag -Value 'evet'
    }
  }
}

function Remove-All {
  Set-HostsBlock @()
  foreach ($k in $ChromiumKeys) {
    foreach ($name in $PolicyDwords.Keys) { Remove-ItemProperty -Path $k -Name $name -Force }
    Remove-ItemProperty -Path $k -Name 'DnsOverHttpsMode' -Force
    Remove-Item -Path "$k\URLBlocklist" -Recurse -Force
  }
  if (Test-Path $FfFlag) {
    foreach ($ff in @("$env:ProgramFiles\Mozilla Firefox", "${env:ProgramFiles(x86)}\Mozilla Firefox")) {
      Remove-Item (Join-Path $ff 'distribution\policies.json') -Force
    }
    Remove-Item $FfFlag -Force
  }
  Remove-Item $StartVbs -Force
  Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" | Where-Object { $_.CommandLine -match 'izleyici\.ps1' } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
  schtasks /Delete /TN 'IffetKalkani' /F 2>$null | Out-Null
  schtasks /Delete /TN 'IffetKalkaniBaslangic' /F 2>$null | Out-Null
  Remove-Item $ReqFile -Force
}

function Apply {
  # Kaldırma isteği 30 dk'yı doldurduysa kalkanı kaldır
  if (Test-Path $ReqFile) {
    $mins = ([DateTime]::UtcNow.Ticks - [long]((Get-Content $ReqFile -Raw).Trim())) / 600000000.0
    if ($mins -ge $WaitMin) { Remove-All; return }
  }
  $d = Get-Domains
  Set-HostsBlock $d
  Set-BrowserPolicies $d
  Ensure-Watcher
}

if (-not (Is-Admin)) { Write-Host 'Yonetici olarak calistirmalisin (kur.bat bunu kendisi yapar).'; exit 1 }
New-Item -ItemType Directory -Path $Dir -Force | Out-Null

switch ($Mode) {
  'Install' {
    Copy-Item -Path $PSCommandPath -Destination $Self -Force
    Copy-Item -Path (Join-Path $PSScriptRoot 'izleyici.ps1') -Destination $Watcher -Force
    Remove-Item $ReqFile -Force
    Apply
    $tr = "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File $Self -Mode Apply"
    # Her 10 dakikada bir ve her açılışta kuralları geri yükler (silinse bile geri gelir)
    schtasks /Create /TN 'IffetKalkani' /SC MINUTE /MO 10 /RU SYSTEM /RL HIGHEST /F /TR $tr | Out-Null
    schtasks /Create /TN 'IffetKalkaniBaslangic' /SC ONSTART /RU SYSTEM /RL HIGHEST /F /TR $tr | Out-Null
    # İzleyiciyi hemen başlat (sonraki açılışlarda kendiliğinden başlar)
    Start-Process -FilePath 'wscript.exe' -ArgumentList "`"$StartVbs`""
    Write-Host ''
    Write-Host 'Iffet Kalkani kuruldu. Allah yardimcin olsun.' -ForegroundColor Green
    Write-Host '- Sekme adinda +18 bir sey gecerse sekme kapanir, ekrani 2 dk ayetler kaplar' 
    Write-Host '- +18 siteler, Reddit, X, Telegram bilgisayarin tamaminda kapali'
    Write-Host '- Chrome/Edge/Brave/Firefox: gizli sekme kapali, guvenli arama zorunlu'
    Write-Host '- Kurallar her 10 dakikada bir kendini geri yukler'
    Write-Host '- Tarayicilari kapatip yeniden ac.'
  }
  'Apply' { Apply }
  'RequestRemove' {
    if (-not (Test-Path $ReqFile)) {
      Set-Content -Path $ReqFile -Value ([DateTime]::UtcNow.Ticks)
    }
    $mins = ([DateTime]::UtcNow.Ticks - [long]((Get-Content $ReqFile -Raw).Trim())) / 600000000.0
    $left = [math]::Max(0, [math]::Ceiling($WaitMin - $mins))
    Write-Host ''
    Write-Host "Kaldirma istegi alindi. Kalkan en erken $left dakika sonra kendiliginden kalkacak." -ForegroundColor Yellow
    Write-Host 'Bu karari durtu aninda veriyorsan vazgec.bat ile iptal et.'
    Write-Host '"Kim Allah''tan sakinirsa Allah ona bir cikis yolu acar." (Talak, 2)'
  }
  'CancelRemove' {
    Remove-Item $ReqFile -Force
    Write-Host 'Kaldirma istegi iptal edildi. Helal olsun.' -ForegroundColor Green
  }
}
