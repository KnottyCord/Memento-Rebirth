<#
Memento Rebirth: automatic setup of a stock Memento frame, from a Windows PC.

    powershell -ExecutionPolicy Bypass -File setup.ps1

What it does, asking before each part: downloads Android's adb and the latest Memento Rebirth
release, asks for the Wi-Fi name and password, prepares a FAT32 USB key, then, over the frame's
DEBUG serial connector, makes a full backup of the frame on the USB key and installs root over
Wi-Fi. Then, over Wi-Fi: copies the backup to the PC (checksums verified), installs the app,
makes it the home screen (the stock app is disabled, reversible) and opens the frame's page.

Options:
    -Files <folder>   use su, boot.sh and the APK from this folder instead of the GitHub release
    -SkipBackup       no backup (NOT recommended: only if you already have one)
    -FromAdb <ip>     the serial part is already done: continue from the Wi-Fi part
    -Lang en|fr       skip the language question
    -Check            only check this PC is ready (downloads, release checksum, adb key, USB keys,
                      serial ports); changes nothing on any frame
Works on the 25" and the 35" frame (same board; the backup size is read from the frame itself).
See docs/GUIDE.md, "Automatic setup". Tested by tools/test_setup.ps1.
#>
param([string]$Files, [switch]$SkipBackup, [string]$FromAdb, [string]$Lang = '', [switch]$Check)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Repo = 'KnottyCord/Memento-Rebirth'
$Work = Join-Path $env:LOCALAPPDATA 'MementoRebirth'
$Desktop = [Environment]::GetFolderPath('Desktop')
New-Item -ItemType Directory -Force $Work | Out-Null

# ---------------------------------------------------------------- texts (English, French)
$T = @{
  en = @{
    title = 'Memento Rebirth setup'
    step = 'Step {0} of 7: {1}'
    s1 = 'Downloading tools'; s2 = 'Getting Memento Rebirth'; s3 = 'Wi-Fi'; s4 = 'USB key'
    s5 = 'Serial cable: backup and root'; s6 = 'Copying the backup to this PC'; s7 = 'Installing the app'
    ok = 'OK'; enter = 'Press Enter to continue'; yes = 'y'
    ssid = 'Name of your Wi-Fi network (2.4 GHz)'; pass = 'Wi-Fi password'
    nokey = 'No FAT32 USB key with 4 GB free found. Plug one in, then press Enter.'
    pickkey = 'USB key to use (letter)'; keyok = 'Files copied to {0}:'
    nosu = 'The file "su" is missing. Get it from the latest release, or build it (docs/GUIDE.md).'
    badsha = 'The downloaded app is damaged (checksum mismatch). Run this again.'
    checkok = 'This PC is ready. USB keys found: {0}. Serial ports: {1}. Nothing was changed on any frame.'
    plug = @'
Now:
 1. Unplug the frame's power. Open the back (docs/GUIDE.md, "Open the frame").
 2. Plug the USB key into the frame.
 3. Connect the serial adapter to the white DEBUG connector: GND to GND, adapter RX to TX,
    adapter TX to RX. 3.3 V ONLY. Never connect a power wire.
 4. Plug the adapter into this PC.
'@
    port = 'Serial port to use'; noport = 'No serial port found. Plug the adapter in, then press Enter.'
    power = 'Plug the frame power back in now. Waiting for its shell (up to 3 minutes)...'
    noshell = 'No answer from the frame. Check RX/TX (try swapping them) and the port, then run this again.'
    shell = 'Frame shell reached.'
    backup = 'Backing up the frame on the USB key (about 25 minutes, do not unplug anything)...'
    install = 'Installing ADB over Wi-Fi with root...'
    reboot = 'Restarting the frame (about 2 minutes)...'
    ip = 'Frame address: {0}'; noip = 'The frame did not join the Wi-Fi. Check the name and password, then run again with -FromAdb <ip> once it is on.'
    adbok = 'Root over Wi-Fi works.'; adbfail = 'Cannot reach the frame over Wi-Fi at {0}.'
    pull = 'Copying the backup to {0} (about 15 minutes over Wi-Fi)...'
    md5ok = 'Backup verified: every checksum matches.'; md5bad = 'Checksum mismatch: {0}. Keep the USB key; do not continue without a good backup.'
    app = 'Installing Memento Rebirth and making it the home screen...'
    done = 'Done. The frame shows your photos; open http://memento-rebirth.local on a phone on the same Wi-Fi.'
    serialdone = 'The serial cable can be unplugged and the frame closed.'
  }
  fr = @{
    title = 'Installation de Memento Rebirth'
    step = 'Étape {0} sur 7 : {1}'
    s1 = 'Téléchargement des outils'; s2 = 'Récupération de Memento Rebirth'; s3 = 'Wi-Fi'; s4 = 'Clé USB'
    s5 = 'Câble série : sauvegarde et root'; s6 = 'Copie de la sauvegarde sur ce PC'; s7 = "Installation de l'appli"
    ok = 'OK'; enter = 'Appuyez sur Entrée pour continuer'; yes = 'o'
    ssid = 'Nom de votre réseau Wi-Fi (2,4 GHz)'; pass = 'Mot de passe Wi-Fi'
    nokey = 'Aucune clé USB FAT32 avec 4 Go libres. Branchez-en une, puis appuyez sur Entrée.'
    pickkey = 'Clé USB à utiliser (lettre)'; keyok = 'Fichiers copiés sur {0}:'
    nosu = 'Le fichier « su » manque. Prenez-le dans la dernière version, ou compilez-le (docs/GUIDE.md).'
    badsha = "L'appli téléchargée est abîmée (somme de contrôle différente). Relancez."
    checkok = "Ce PC est prêt. Clés USB trouvées : {0}. Ports série : {1}. Rien n'a été changé sur aucun cadre."
    plug = @"
Maintenant :
 1. Débranchez le cadre. Ouvrez le dos (docs/GUIDE.md, section « Open the frame »).
 2. Branchez la clé USB dans le cadre.
 3. Reliez l'adaptateur série au connecteur blanc DEBUG : GND à GND, RX de l'adaptateur à TX,
    TX de l'adaptateur à RX. 3,3 V SEULEMENT. Ne branchez jamais de fil d'alimentation.
 4. Branchez l'adaptateur dans ce PC.
"@
    port = 'Port série à utiliser'; noport = "Aucun port série. Branchez l'adaptateur, puis appuyez sur Entrée."
    power = "Rebranchez le cadre maintenant. Attente de sa console (jusqu'à 3 minutes)..."
    noshell = 'Le cadre ne répond pas. Vérifiez RX/TX (essayez de les inverser) et le port, puis relancez.'
    shell = 'Console du cadre atteinte.'
    backup = 'Sauvegarde du cadre sur la clé USB (environ 25 minutes, ne débranchez rien)...'
    install = "Installation d'ADB par Wi-Fi avec root..."
    reboot = 'Redémarrage du cadre (environ 2 minutes)...'
    ip = 'Adresse du cadre : {0}'; noip = "Le cadre n'a pas rejoint le Wi-Fi. Vérifiez le nom et le mot de passe, puis relancez avec -FromAdb <ip> une fois connecté."
    adbok = 'Root par Wi-Fi fonctionne.'; adbfail = 'Impossible de joindre le cadre par Wi-Fi à {0}.'
    pull = 'Copie de la sauvegarde vers {0} (environ 15 minutes par Wi-Fi)...'
    md5ok = 'Sauvegarde vérifiée : toutes les sommes de contrôle correspondent.'; md5bad = 'Somme de contrôle différente : {0}. Gardez la clé USB; ne continuez pas sans bonne sauvegarde.'
    app = "Installation de Memento Rebirth comme écran d'accueil..."
    done = 'Terminé. Le cadre affiche vos photos; ouvrez http://memento-rebirth.local sur un téléphone branché au même Wi-Fi.'
    serialdone = 'Vous pouvez débrancher le câble série et refermer le cadre.'
  }
}
# Saved as UTF-8 with a BOM: Windows PowerShell 5.1 then reads the accents correctly.
function Tx([string]$key) { $s = $T[$Lang][$key]; if ($args.Count) { $s = $s -f $args }; $s }
function Step([int]$n, [string]$key) { Write-Host ''; Write-Host (Tx 'step' $n (Tx $key)) -ForegroundColor Yellow }
function Ok([string]$msg) { Write-Host "  $msg" -ForegroundColor Green }
function Fail([string]$msg) { Write-Host "  $msg" -ForegroundColor Red; exit 1 }

# ---------------------------------------------------------------- ADB key in the frame's format
# The frame's adbd (Amlogic KitKat) wants a 1036-byte key: len=64, n0inv, n[128], rr[128], exponent
# (mincrypt with RSANUMWORDS=128; normal keys are 524 bytes). Same as tools/make_frame_adbkey.py.
function ConvertTo-FrameKey([string]$pubFile) {
  Add-Type -AssemblyName System.Numerics
  $raw = [Convert]::FromBase64String(((Get-Content $pubFile -Raw).Trim() -split ' ')[0])
  if ([BitConverter]::ToUInt32($raw, 0) -ne 64) { throw "not a 2048-bit adb key" }
  $nBytes = New-Object byte[] 257                    # little endian, extra 0 byte = positive
  [Array]::Copy($raw, 8, $nBytes, 0, 256)
  $n = New-Object System.Numerics.BigInteger (,$nBytes)
  $e = [BitConverter]::ToUInt32($raw, 520)
  $two32 = [System.Numerics.BigInteger]::Pow(2, 32)
  $n0 = [System.Numerics.BigInteger]::Remainder($n, $two32)
  $inv = [System.Numerics.BigInteger]::ModPow($n0, [System.Numerics.BigInteger]::Pow(2, 31) - 1, $two32)  # n0^-1 mod 2^32 (n0 odd)
  $n0inv = ($two32 - $inv) % $two32
  $rr = [System.Numerics.BigInteger]::ModPow(2, 4096, $n)
  $blob = New-Object System.Collections.Generic.List[byte]
  $blob.AddRange([BitConverter]::GetBytes([uint32]64))
  $blob.AddRange([BitConverter]::GetBytes([uint32]([string]$n0inv)))
  foreach ($v in @($n, $rr)) {
    $b = New-Object byte[] 512
    $vb = $v.ToByteArray(); [Array]::Copy($vb, 0, $b, 0, [Math]::Min($vb.Length, 512))
    $blob.AddRange($b)
  }
  $blob.AddRange([BitConverter]::GetBytes([uint32]$e))
  [Convert]::ToBase64String($blob.ToArray()) + ' memento-rebirth'
}

# ---------------------------------------------------------------- serial console
$script:Port = $null
$script:Mark = 0
function Send-Line([string]$cmd, [int]$timeoutSec = 30) {
  # Runs one command and waits for its end marker; the shell echo shows __END""_n, the output __END_n.
  $script:Mark++
  $marker = "__END_$($script:Mark)"
  $script:Port.Write($cmd + "; echo __END`"`"_$($script:Mark)`r")
  $buf = ''
  $end = (Get-Date).AddSeconds($timeoutSec)
  while ((Get-Date) -lt $end) {
    Start-Sleep -Milliseconds 200
    $buf += $script:Port.ReadExisting()
    if ($buf.Contains($marker)) { return $buf }  # the echoed command shows __END""_n, never __END_n
  }
  throw "timeout: $cmd"
}

function Wait-Shell([int]$timeoutSec) {
  $end = (Get-Date).AddSeconds($timeoutSec)
  while ((Get-Date) -lt $end) {
    $script:Port.Write("`r")
    Start-Sleep -Seconds 2
    if ($script:Port.ReadExisting() -match 'root@\S+:/ #') { return $true }
  }
  return $false
}

# The frame's own partition table says where "data" starts: everything before it is backed up
# whole (1740 MiB on the 25" frame; read, not assumed, so other sizes work too).
$HeadCmd = 'H=1740; for p in /sys/class/block/mmcblk0p*; do grep -q ''^PARTNAME=data$'' $p/uevent 2>/dev/null && H=$(( $(cat $p/start) / 2048 )); done; echo HEAD=$H'

function Get-UsbKeys {
  @(Get-Volume | Where-Object { $_.DriveType -eq 'Removable' -and $_.FileSystem -eq 'FAT32' -and $_.SizeRemaining -gt 4GB -and $_.DriveLetter })
}

if ($MyInvocation.InvocationName -eq '.') { return }  # dot-sourced by tools/test_setup.ps1: functions only

# ================================================================= start
Write-Host ''
if ($Lang -ne 'en' -and $Lang -ne 'fr') {
  $choice = Read-Host 'Language / Langue: 1 = English, 2 = Francais'
  $Lang = if ($choice -eq '2') { 'fr' } else { 'en' }
}
Write-Host (Tx 'title') -ForegroundColor Cyan

# 1. adb from Google
Step 1 's1'
$adb = Join-Path $Work 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
  $zip = Join-Path $Work 'platform-tools.zip'
  Invoke-WebRequest 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip -UseBasicParsing
  Expand-Archive $zip -DestinationPath $Work -Force
}
& $adb start-server | Out-Null      # also creates the PC's adb key on first run
Ok (Tx 'ok')

# 2. su, boot.sh and the app: from -Files, else from the latest GitHub release
Step 2 's2'
$Pkg = Join-Path $Work 'release'
New-Item -ItemType Directory -Force $Pkg | Out-Null
if ($Files) {
  Copy-Item (Join-Path $Files '*') $Pkg -Force
} else {
  $rel = Invoke-RestMethod "https://api.github.com/repos/$Repo/releases/latest" -Headers @{ 'User-Agent' = 'memento-rebirth-setup' }
  foreach ($a in $rel.assets) {
    if ($a.name -match '\.apk$|\.apk\.sha256$|^su$|^boot\.sh$') { Invoke-WebRequest $a.browser_download_url -OutFile (Join-Path $Pkg $a.name) -UseBasicParsing }
  }
}
$apk = Get-ChildItem $Pkg -Filter *.apk | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not (Test-Path (Join-Path $Pkg 'su')) -or -not (Test-Path (Join-Path $Pkg 'boot.sh')) -or -not $apk) { Fail (Tx 'nosu') }
$shaFile = "$($apk.FullName).sha256"
if (Test-Path $shaFile) {  # published with every release (GUIDE.md, Releases and the shared signing key)
  $want = ((Get-Content $shaFile -Raw).Trim() -split '\s+')[0]
  if ((Get-FileHash $apk.FullName -Algorithm SHA256).Hash -ne $want.ToUpper()) { Fail (Tx 'badsha') }
}
Ok $apk.Name

$frameKey = ConvertTo-FrameKey (Join-Path $env:USERPROFILE '.android\adbkey.pub')

if ($Check) {
  $keys = Get-UsbKeys
  $ports = [IO.Ports.SerialPort]::GetPortNames()
  Ok (Tx 'checkok' $(if ($keys.Count) { ($keys | ForEach-Object { "$($_.DriveLetter):" }) -join ' ' } else { '-' }) $(if ($ports) { $ports -join ' ' } else { '-' }))
  exit 0
}

if (-not $FromAdb) {
  # 3. Wi-Fi name and password, for WifiSetup.txt (read by the stock app at the next boot)
  Step 3 's3'
  $ssid = Read-Host (Tx 'ssid')
  $sec = Read-Host (Tx 'pass') -AsSecureString
  $wifiPass = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))

  # 4. USB key: FAT32 with 4 GB free (the backup takes about 3 GB)
  Step 4 's4'
  while ($true) {
    $keys = Get-UsbKeys
    if ($keys.Count) { break }
    Read-Host (Tx 'nokey') | Out-Null
  }
  $keys | ForEach-Object { Write-Host ("  {0}:  {1}  {2:N1} GB free" -f $_.DriveLetter, $_.FileSystemLabel, ($_.SizeRemaining / 1GB)) }
  $letter = if ($keys.Count -eq 1) { [string]$keys[0].DriveLetter } else { (Read-Host (Tx 'pickkey')).Trim(':').ToUpper() }
  $usb = "${letter}:\"
  Copy-Item (Join-Path $Pkg 'su'), (Join-Path $Pkg 'boot.sh') $usb -Force
  [IO.File]::WriteAllText((Join-Path $usb 'adb_keys_frame'), $frameKey + "`n")
  [IO.File]::WriteAllText((Join-Path $usb 'WifiSetup.txt'), "$ssid`r`n$wifiPass`r`n")  # no BOM
  Ok (Tx 'keyok' $letter)

  # 5. Serial: backup, then root over Wi-Fi (GUIDE.md, "Manual setup" has the same commands)
  Step 5 's5'
  Write-Host (Tx 'plug')
  Read-Host (Tx 'enter') | Out-Null
  while (-not ($ports = [IO.Ports.SerialPort]::GetPortNames())) { Read-Host (Tx 'noport') | Out-Null }
  $portName = if ($ports.Count -eq 1) { $ports[0] } else { Write-Host ('  ' + ($ports -join '  ')); Read-Host (Tx 'port') }
  $script:Port = New-Object IO.Ports.SerialPort $portName, 115200, 'None', 8, 'One'
  $script:Port.Handshake = 'None'      # XON/XOFF would block everything
  $script:Port.Open()
  Write-Host (Tx 'power')
  if (-not (Wait-Shell 180)) { Fail (Tx 'noshell') }
  Ok (Tx 'shell')
  Send-Line 'echo 1 > /proc/sys/kernel/printk' | Out-Null      # kernel messages would cut our commands
  Send-Line 'am force-stop com.adrenaline.cadre' | Out-Null
  Send-Line 'U=/storage/external_storage/sda1' | Out-Null
  if ((Send-Line 'ls $U/su $U/boot.sh $U/adb_keys_frame') -match 'No such file') { Fail 'USB key not found in the frame (/storage/external_storage/sda1)' }

  if (-not $SkipBackup) {
    Write-Host (Tx 'backup')
    Send-Line 'B=$U/memento_backup; mkdir -p $B' | Out-Null
    if ((Send-Line $HeadCmd) -notmatch 'HEAD=(\d+)') { Fail 'Cannot read the partition table' }
    $head = $Matches[1]
    Send-Line "dd if=/dev/block/mmcblk0 of=`$B/emmc_head_${head}M.img bs=1048576 count=$head" 900 | Out-Null
    Send-Line 'dd if=/dev/block/mmcblk0boot0 of=$B/boot0.img; dd if=/dev/block/mmcblk0boot1 of=$B/boot1.img' 120 | Out-Null
    # busybox here has 32-bit file sizes: chunks under 2 GiB
    Send-Line 'dd if=/dev/block/data bs=1048576 | /system/xbin/busybox gzip -1 | /system/xbin/busybox split -b 1900m - $B/data.img.gz.part_' 3600 | Out-Null
    Send-Line 'cd $B && /system/xbin/busybox md5sum emmc_head_*.img boot0.img boot1.img data.img.gz.part_* > md5.txt; cd /; sync' 1800 | Out-Null
    Ok 'memento_backup'
  }

  Write-Host (Tx 'install')
  foreach ($c in @(
      'mkdir -p /data/misc/adb',
      'cp $U/adb_keys_frame /data/misc/adb/adb_keys',
      'chown system:shell /data/misc/adb /data/misc/adb/adb_keys; chmod 2750 /data/misc/adb; chmod 640 /data/misc/adb/adb_keys',
      '/system/xbin/busybox mount -o remount,rw /system',
      'cp $U/su /system/xbin/su; chown root:root /system/xbin/su; chmod 755 /system/xbin/su; restorecon /system/xbin/su',
      'mkdir -p /system/etc/rebirth; cp $U/boot.sh /system/etc/rebirth/boot.sh; chmod 755 /system/etc/rebirth/boot.sh',
      'grep -q rebirth/boot.sh /system/etc/install-recovery.sh || { echo "" >> /system/etc/install-recovery.sh; echo "/system/bin/sh /system/etc/rebirth/boot.sh" >> /system/etc/install-recovery.sh; }',
      '/system/xbin/busybox mount -o remount,ro /system',
      'settings put global adb_enabled 1',
      'setprop persist.adb.tcp.port 5555; setprop persist.sys.usb.config mtp,adb')) {
    Send-Line $c 60 | Out-Null
  }
  Write-Host (Tx 'reboot')
  $script:Port.Write("reboot`r")
  Start-Sleep -Seconds 20
  if (-not (Wait-Shell 240)) { Fail (Tx 'noshell') }
  Send-Line 'echo 1 > /proc/sys/kernel/printk' | Out-Null
  # The stock app reads WifiSetup.txt at boot; wait for an address on wlan0.
  $FromAdb = $null
  for ($i = 0; $i -lt 40 -and -not $FromAdb; $i++) {
    Start-Sleep -Seconds 5
    $out = Send-Line 'netcfg | grep wlan0'
    if ($out -match 'wlan0\s+UP\s+(\d+\.\d+\.\d+\.\d+)' -and $Matches[1] -ne '0.0.0.0') { $FromAdb = $Matches[1] }
  }
  $script:Port.Close()
  if (-not $FromAdb) { Fail (Tx 'noip') }
  Ok (Tx 'ip' $FromAdb)
}

# 6. Over Wi-Fi: root check, then the backup to the PC with checksums
Step 6 's6'
$dev = "${FromAdb}:5555"
& $adb connect $dev | Out-Null
$id = & $adb -s $dev shell su -c id
if ("$id" -notmatch 'uid=0') { Fail (Tx 'adbfail' $FromAdb) }
Ok (Tx 'adbok')
if (-not $SkipBackup) {
  $dest = Join-Path $Desktop ('memento_backup_' + (Get-Date -Format 'yyyyMMdd_HHmm'))  # never over an older backup
  Write-Host (Tx 'pull' $dest)
  & $adb -s $dev pull /storage/external_storage/sda1/memento_backup $dest | Out-Null
  foreach ($line in Get-Content (Join-Path $dest 'md5.txt')) {
    $h, $f = $line -split '\s+', 2
    if ((Get-FileHash (Join-Path $dest $f) -Algorithm MD5).Hash -ne $h.ToUpper()) { Fail (Tx 'md5bad' $f) }
  }
  Ok (Tx 'md5ok')
}

# 7. The app as the home screen; the stock app and the Home Sample launcher disabled (pm enable undoes it)
Step 7 's7'
Write-Host (Tx 'app')
& $adb -s $dev install -r $apk.FullName | Out-Null
& $adb -s $dev shell su -c 'pm disable com.example.android.home' | Out-Null
& $adb -s $dev shell su -c 'pm disable com.adrenaline.cadre' | Out-Null
& $adb -s $dev reboot
Write-Host (Tx 'reboot')
Start-Sleep -Seconds 100
for ($i = 0; $i -lt 12; $i++) {
  & $adb connect $dev | Out-Null
  if ((& $adb -s $dev shell getprop sys.boot_completed) -match '1') { break }
  Start-Sleep -Seconds 10
}
Ok (Tx 'done')
Write-Host (Tx 'serialdone')
Start-Process 'http://memento-rebirth.local'
