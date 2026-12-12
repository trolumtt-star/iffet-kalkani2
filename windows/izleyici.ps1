# İffet Kalkanı - Windows sekme adı izleyicisi
# Tarayıcıda açık sayfanın adında +18 bir şey geçerse: sekmeyi kapatır, ekranı 2 dakika ayetler kaplar.
$ErrorActionPreference = 'SilentlyContinue'

# Aynı anda tek kopya çalışsın
$mtx = New-Object System.Threading.Mutex($false, 'Global\IffetKalkaniIzleyici')
if (-not $mtx.WaitOne(0)) { exit }

Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public static class KalkanWin {
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  public static string Title(IntPtr h) { var sb = new StringBuilder(1024); GetWindowText(h, sb, 1024); return sb.ToString(); }
  public static uint Pid(IntPtr h) { uint p; GetWindowThreadProcessId(h, out p); return p; }
}
"@

$Browsers = @('chrome','msedge','firefox','brave','opera','opera_gx','vivaldi','browser','yandex','waterfox','librewolf','thorium','chromium','iexplore')
$Players  = @('vlc','mpc-hc','mpc-hc64','mpc-be64','wmplayer','potplayer','potplayermini64','video.ui','microsoft.media.player','kmplayer','gom')
$Trusted  = @('world chaos','geopolitics 3d','iffet kalkani')

$tr = [Globalization.CultureInfo]::GetCultureInfo('tr-TR')
$Part  = 'porn|xvideos|xnxx|xhamster|redtube|youporn|spankbang|onlyfans|brazzers|chaturbate|stripchat|bongacams|livejasmin|hentai|rule34|nhentai|nsfw|erotik|erotic|milf|bdsm|camgirl|blowjob|ifsa video|ifsa izle|turbanli ifsa|liseli ifsa|unlu ifsa|missav|jable|javhd|fapello|erome|coomer|kemono|redgifs|thothub|fansly'
$Whole = '(^|[^a-z0-9])(sex|seks|sexy|seksi|nude|nudes|xxx|escort|amcik|porno)([^a-z0-9]|$)'
$Plus18 = '(^|[^0-9+])(\+18|18\+)([^0-9]|$)'

function Test-Bad([string]$title) {
  $low = $title.ToLower($tr)
  $light = $low.Replace('ş','s')                     # ı korunur: "sıkış" engellenmesin, "sikiş" engellensin
  if ($light -match '(^|[^a-zıçğöşü])sikis') { return $true }
  $n = $low.Replace('ı','i').Replace('ş','s').Replace('ç','c').Replace('ğ','g').Replace('ü','u').Replace('ö','o')
  foreach ($t in $Trusted) { if ($n.Contains($t)) { return $false } }
  return ($n -match $Part) -or ($n -match $Whole) -or ($n -match $Plus18)
}

$Verses = @(
  @('أَعُوذُ بِاللَّهِ مِنَ الشَّيْطَانِ الرَّجِيمِ', 'Kovulmuş şeytanın şerrinden Allah''a sığınırım.', 'Eûzü besmele'),
  @('قُلْ لِلْمُؤْمِنِينَ يَغُضُّوا مِنْ أَبْصَارِهِمْ وَيَحْفَظُوا فُرُوجَهُمْ', 'Mü''min erkeklere söyle: Gözlerini haramdan sakınsınlar ve iffetlerini korusunlar. Bu onlar için daha temizdir.', 'Nur Suresi, 30'),
  @('وَلَا تَقْرَبُوا الزِّنَا ۖ إِنَّهُ كَانَ فَاحِشَةً وَسَاءَ سَبِيلًا', 'Zinaya yaklaşmayın bile. Çünkü o bir hayasızlıktır ve çok kötü bir yoldur.', 'İsra Suresi, 32'),
  @('قُلْ يَا عِبَادِيَ الَّذِينَ أَسْرَفُوا عَلَىٰ أَنْفُسِهِمْ لَا تَقْنَطُوا مِنْ رَحْمَةِ اللَّهِ', 'Ey nefislerine karşı aşırı giden kullarım! Allah''ın rahmetinden ümidinizi kesmeyin. Allah bütün günahları bağışlar.', 'Zümer Suresi, 53'),
  @('فَإِنَّ مَعَ الْعُسْرِ يُسْرًا ۝ إِنَّ مَعَ الْعُسْرِ يُسْرًا', 'Şüphesiz zorlukla beraber bir kolaylık vardır. Evet, zorlukla beraber bir kolaylık vardır.', 'İnşirah Suresi, 5-6'),
  @('وَمَنْ يَتَّقِ اللَّهَ يَجْعَلْ لَهُ مَخْرَجًا', 'Kim Allah''tan sakınırsa Allah ona bir çıkış yolu açar.', 'Talak Suresi, 2'),
  @('وَإِمَّا يَنْزَغَنَّكَ مِنَ الشَّيْطَانِ نَزْغٌ فَاسْتَعِذْ بِاللَّهِ', 'Eğer şeytandan bir kışkırtma seni dürterse hemen Allah''a sığın.', 'A''raf Suresi, 200'),
  @('أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ', 'Bilin ki kalpler ancak Allah''ı anmakla huzur bulur.', 'Ra''d Suresi, 28'),
  @('وَالَّذِينَ جَاهَدُوا فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا', 'Bizim uğrumuzda mücadele edenleri elbette yollarımıza ulaştıracağız.', 'Ankebut Suresi, 69'),
  @('قَالَ رَبِّ السِّجْنُ أَحَبُّ إِلَيَّ مِمَّا يَدْعُونَنِي إِلَيْهِ', 'Rabbim! Zindan bana, bunların beni çağırdığı şeyden daha sevimlidir.', 'Yusuf Suresi, 33')
)
$Tips = @('Kalk, abdest al ve iki rekat namaz kıl.', 'Bilgisayardan kalk, 5 dakika yürü.', 'Bir bardak su iç, yüzünü yıka.', '20 şınav çek.', 'Bir arkadaşını ara, yalnız kalma.')

function Show-Shield([string]$reason) {
  $f = New-Object Windows.Forms.Form
  $f.FormBorderStyle = 'None'; $f.WindowState = 'Maximized'; $f.TopMost = $true; $f.ShowInTaskbar = $false
  $f.BackColor = [Drawing.Color]::FromArgb(11, 42, 34); $f.KeyPreview = $true
  $gold = [Drawing.Color]::FromArgb(227, 194, 107); $white = [Drawing.Color]::FromArgb(244, 241, 232)
  $end = (Get-Date).AddMinutes(2)

  $panel = New-Object Windows.Forms.TableLayoutPanel
  $panel.Dock = 'Fill'; $panel.ColumnCount = 1; $panel.RowCount = 7; $panel.Padding = '80,60,80,60'
  function L($text, $size, $color, $bold) {
    $l = New-Object Windows.Forms.Label
    $l.Text = $text; $l.ForeColor = $color; $l.Dock = 'Fill'; $l.TextAlign = 'MiddleCenter'; $l.AutoSize = $false
    $style = if ($bold) { [Drawing.FontStyle]::Bold } else { [Drawing.FontStyle]::Regular }
    $l.Font = New-Object Drawing.Font('Segoe UI', $size, $style); $l
  }
  $t1 = L 'Dur kardeşim' 40 $white $true
  $t2 = L $reason 16 ([Drawing.Color]::FromArgb(243, 226, 176)) $false
  $ar = L '' 30 $gold $false; $ar.RightToLeft = 'Yes'
  $ml = L '' 22 $white $false
  $src = L '' 14 $gold $true
  $tip = L ('Şimdi: ' + ($Tips | Get-Random)) 15 ([Drawing.Color]::FromArgb(169, 191, 182)) $false
  $cd = L '02:00' 36 $gold $true
  foreach ($c in @($t1,$t2,$ar,$ml,$src,$tip,$cd)) { $panel.Controls.Add($c) }
  foreach ($h in @(14,8,22,26,6,10,14)) { [void]$panel.RowStyles.Add((New-Object Windows.Forms.RowStyle('Percent', $h))) }
  $f.Controls.Add($panel)

  $script:vi = Get-Random -Maximum $Verses.Count
  $setVerse = { $v = $Verses[$script:vi % $Verses.Count]; $ar.Text = $v[0]; $ml.Text = '“' + $v[1] + '”'; $src.Text = '— ' + $v[2]; $script:vi++ }
  & $setVerse
  $tick = 0
  $timer = New-Object Windows.Forms.Timer; $timer.Interval = 500
  $timer.Add_Tick({
    $left = $end - (Get-Date)
    if ($left.TotalSeconds -le 0) { $timer.Stop(); $f.Tag = 'bitti'; $f.Close(); return }
    $cd.Text = '{0:00}:{1:00}' -f [math]::Floor($left.TotalMinutes), $left.Seconds
    $script:tick++; if ($script:tick % 30 -eq 0) { & $setVerse }   # 15 sn'de bir yeni ayet
    $f.TopMost = $true; $f.Activate()
  })
  $f.Add_FormClosing({ param($s, $e) if ($f.Tag -ne 'bitti') { $e.Cancel = $true } })   # Alt+F4 ile kapanmaz
  $timer.Start()
  [void]$f.ShowDialog()
}

while ($true) {
  try {
    $h = [KalkanWin]::GetForegroundWindow()
    $title = [KalkanWin]::Title($h)
    if ($title) {
      $p = Get-Process -Id ([KalkanWin]::Pid($h))
      $name = $p.ProcessName.ToLower()
      if (($Browsers -contains $name -or $Players -contains $name) -and (Test-Bad $title)) {
        if ($Browsers -contains $name) {
          [void][KalkanWin]::SetForegroundWindow($h)
          [Windows.Forms.SendKeys]::SendWait('^w')          # sekmeyi kapat
        } else {
          Stop-Process -Id $p.Id -Force                     # video oynatıcıyı kapat
        }
        Show-Shield 'Açtığın sayfanın adında +18 içerik vardı. Sekme kapatıldı.'
      }
    }
  } catch {}
  Start-Sleep -Milliseconds 700
}
