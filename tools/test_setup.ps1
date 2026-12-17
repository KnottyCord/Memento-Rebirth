# Checks for tools/setup.ps1 that need no frame: the adb key conversion, the backup size read
# from the partition table, and the serial conversation against a simulated frame shell.
#     powershell -ExecutionPolicy Bypass -File tools\test_setup.ps1
# Prints PASS or FAIL per check; exits 1 if any failed.

$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
. (Join-Path $here 'setup.ps1')           # functions only (setup.ps1 returns when dot-sourced)
$Lang = 'en'
$script:failed = 0
function Check([string]$name, [bool]$ok) {
  if ($ok) { Write-Host "PASS  $name" -ForegroundColor Green } else { Write-Host "FAIL  $name" -ForegroundColor Red; $script:failed++ }
}

# ---- 1. adb key in the frame's 1036-byte format, built from a throwaway key
$tmp = Join-Path ([IO.Path]::GetTempPath()) ('mr-test-' + [Guid]::NewGuid())
New-Item -ItemType Directory $tmp | Out-Null
$rsa = New-Object System.Security.Cryptography.RSACryptoServiceProvider 2048
$p = $rsa.ExportParameters($false)
Add-Type -AssemblyName System.Numerics
$nLE = $p.Modulus.Clone(); [Array]::Reverse($nLE)                     # adb keys are little endian
$n = New-Object System.Numerics.BigInteger (,($nLE + [byte[]]@(0)))
$eLE = $p.Exponent.Clone(); [Array]::Reverse($eLE)
$e = [uint32]([string](New-Object System.Numerics.BigInteger (,($eLE + [byte[]]@(0)))))
$pub = New-Object System.Collections.Generic.List[byte]                 # Android's 524-byte public key
$pub.AddRange([BitConverter]::GetBytes([uint32]64)); $pub.AddRange([byte[]]@(0,0,0,0))
$nb = New-Object byte[] 256; [Array]::Copy($nLE, $nb, 256); $pub.AddRange($nb)
$pub.AddRange((New-Object byte[] 256)); $pub.AddRange([BitConverter]::GetBytes([uint32]$e))
$pubFile = Join-Path $tmp 'adbkey.pub'
[IO.File]::WriteAllText($pubFile, [Convert]::ToBase64String($pub.ToArray()) + " test@pc`n")
$frame = ConvertTo-FrameKey $pubFile
$blob = [Convert]::FromBase64String(($frame -split ' ')[0])
Check 'frame key is 1036 bytes, len=64' ($blob.Length -eq 1036 -and [BitConverter]::ToUInt32($blob, 0) -eq 64)
$back = New-Object byte[] 257; [Array]::Copy($blob, 8, $back, 0, 256)
Check 'frame key keeps the modulus' ((New-Object System.Numerics.BigInteger (,$back)) -eq $n)
Check 'frame key keeps the exponent' ([BitConverter]::ToUInt32($blob, 1032) -eq $e)
$n0inv = [BitConverter]::ToUInt32($blob, 4)
$n0 = [uint64]([string][System.Numerics.BigInteger]::Remainder($n, [System.Numerics.BigInteger]::Pow(2, 32)))
Check 'n0inv * n0 = -1 mod 2^32' ((([System.Numerics.BigInteger]$n0inv * $n0 + 1) % [System.Numerics.BigInteger]::Pow(2, 32)) -eq 0)
$python = Get-Command python -ErrorAction SilentlyContinue
if ($python) {  # same bytes as the Python tool
  $py = "import sys; sys.path.insert(0, r'$here'); import base64, struct, make_frame_adbkey as m; " +
        "b = base64.b64decode(open(r'$pubFile').read().split()[0]); n = int.from_bytes(b[8:264], 'little'); e = struct.unpack('<I', b[520:524])[0]; " +
        "print(base64.b64encode(m.frame_key_blob(n, e)).decode())"
  Check 'same as tools/make_frame_adbkey.py' ((& python -c $py).Trim() -eq ($frame -split ' ')[0])
}

# ---- 2. backup size from the partition table ($HeadCmd), run by sh on fake /sys trees
$sh = Get-Command sh -ErrorAction SilentlyContinue
if ($sh) {
  function Head([hashtable]$parts) {
    $root = Join-Path $tmp ('sys' + [Guid]::NewGuid())
    foreach ($k in $parts.Keys) {
      $d = Join-Path $root "mmcblk0p$k"; New-Item -ItemType Directory -Force $d | Out-Null
      if ($parts[$k].name) { [IO.File]::WriteAllText((Join-Path $d 'uevent'), "MAJOR=179`nPARTN=$k`nPARTNAME=$($parts[$k].name)`n") }
      [IO.File]::WriteAllText((Join-Path $d 'start'), "$($parts[$k].start)`n")
    }
    $cmd = $HeadCmd.Replace('/sys/class/block', ($root -replace '\\', '/'))
    (& sh -c $cmd).Trim()
  }
  Check '25" layout: data at 1740 MiB' ((Head @{ 11 = @{ name = 'cri_data'; start = 3530752 }; 12 = @{ name = 'data'; start = 3563520 } }) -eq 'HEAD=1740')
  Check 'another layout: data at 2048 MiB' ((Head @{ 12 = @{ name = 'data'; start = 4194304 } }) -eq 'HEAD=2048')
  Check 'no partition names: 25" default' ((Head @{ 12 = @{ start = 4194304 } }) -eq 'HEAD=1740')
}

# ---- 3. serial conversation with a simulated frame shell (echoes what it gets, like the real one)
class FakeShell {
  [string]$pending = ''
  [string]$ready = ''
  [int]$sinceBoot = 0
  [hashtable]$answers = @{}
  [void] Write([string]$s) {
    $this.pending += $s
    while ($this.pending.Contains("`r")) {
      $i = $this.pending.IndexOf("`r"); $line = $this.pending.Substring(0, $i); $this.pending = $this.pending.Substring($i + 1)
      $this.ready += $line + "`r`n"                                         # echo
      if ($this.sinceBoot++ -lt 2) { continue }                              # still booting: no prompt yet
      if ($line -match '^(.*); echo __END""_(\d+)$') {                     # Send-Line: command, then its marker
        $cmd = $Matches[1]; $mark = $Matches[2]
        if ($cmd -eq 'sleep 999') { return }                                 # never finishes
        if ($this.answers.ContainsKey($cmd)) { $this.ready += $this.answers[$cmd] + "`r`n" }
        $this.ready += "__END_$mark`r`n"
      }
      $this.ready += 'root@n301:/ # '
    }
  }
  [string] ReadExisting() { $o = $this.ready; $this.ready = ''; return $o }
}
$script:Port = [FakeShell]::new()
$script:Port.answers['id'] = 'uid=0(root) gid=0(root) context=u:r:init_shell:s0'
$script:Port.answers[$HeadCmd] = 'HEAD=1740'
Check 'Wait-Shell finds the root prompt' (Wait-Shell 20)
Check 'Send-Line returns the output' ((Send-Line 'id' 5) -match 'uid=0\(root\)')
Check 'Send-Line output carries HEAD=' ((Send-Line $HeadCmd 5) -match 'HEAD=(\d+)' -and $Matches[1] -eq '1740')
$timedOut = $false
try { Send-Line 'sleep 999' 2 | Out-Null } catch { $timedOut = $_.Exception.Message -like 'timeout*' }
Check 'Send-Line times out on a command that never ends' $timedOut
Check 'next command still works after a timeout' ((Send-Line 'id' 5) -match 'uid=0')

Remove-Item -Recurse -Force $tmp
if ($script:failed) { Write-Host "$script:failed check(s) failed" -ForegroundColor Red; exit 1 }
Write-Host 'All setup checks passed.' -ForegroundColor Green
