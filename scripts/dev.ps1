<#
.SYNOPSIS
  作例の業務アプリ（画面とサーバ）を Windows で起動・停止する。

.DESCRIPTION
  画面（Vite、http://localhost:5173/）とサーバ（Spring Boot、http://localhost:8080/）を
  裏で動かし、プロセス番号とログを output\dev に置く。起動の前に、足りないものだけを用意する。
    - node_modules がない、または package-lock.json が新しい：npm install
    - 書体（fonts）がない、または途中で切れている：Google Fonts の配布元から取得（サーバの PDF に使う）
    - サーバの jar がない、または Java のソースが新しい：mvn install -DskipTests
  すでに起動しているものは、用意も作り直し（-Rebuild を含む）もせず、起動済みと知らせるだけにする。
  動いているサーバが開いている jar を mvn install で書き換えようとして失敗しないようにするため。
  変更を反映するときは restart を使う。
  Windows PowerShell 5.1 でも動くように書いている（?? や三項演算子を使わない）。
  このファイルは UTF-8（BOM 付き）で保存する。BOM がないと 5.1 が日本語を読み違える。

.EXAMPLE
  scripts\dev.ps1 start
  scripts\dev.ps1 start -FrontendOnly
  scripts\dev.ps1 stop
  scripts\dev.ps1 status
  scripts\dev.ps1 logs
#>
[CmdletBinding()]
param(
  [Parameter(Position = 0)]
  [ValidateSet('start', 'stop', 'restart', 'status', 'logs')]
  [string]$Command = 'start',
  # 画面だけを起動する（Java がなくても、帳票の見本は画面とブラウザの印刷で使える）
  [switch]$FrontendOnly,
  # 変更の有無にかかわらず、Java のライブラリとサーバを作り直す
  [switch]$Rebuild,
  # 起動後にブラウザを開かない
  [switch]$NoBrowser
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent $PSScriptRoot
$StateDir = Join-Path $Root 'output\dev'
$FontsDir = Join-Path $Root 'fonts'
$BackendDir = Join-Path $Root 'examples\business-app\backend'
$BackendJar = Join-Path $BackendDir 'target\business-app-backend-0.1.0.jar'
# 初回の Spring Boot の起動と Vite の依存の前処理を待てる長さ
$ReadyTimeoutSeconds = 120
$LogTailLines = 30

$Services = [ordered]@{
  backend  = @{ Port = 8080; ReadyUrl = 'http://localhost:8080/api/status'; ProcessName = 'java' }
  frontend = @{ Port = 5173; ReadyUrl = 'http://localhost:5173/'; ProcessName = 'node' }
}

# 帳票の6書体。ファイル名は Java の FontLibrary と packages/pdfbox/scripts/download-fonts.sh と同じ
# （test/consistency/font-files.test.ts で一致を確かめる）
$FontBaseUrl = 'https://raw.githubusercontent.com/google/fonts/main/ofl'
$FontEntries = @(
  'bizudgothic/BIZUDGothic', 'bizudmincho/BIZUDMincho', 'bizudpgothic/BIZUDPGothic',
  'bizudpmincho/BIZUDPMincho', 'zenoldmincho/ZenOldMincho', 'zenmarugothic/ZenMaruGothic'
)

function Write-Step([string]$Message) {
  Write-Host "==> $Message" -ForegroundColor Cyan
}

function Assert-Command([string]$Name, [string]$Hint) {
  if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
    throw "$Name が見つかりません。$Hint"
  }
}

function Invoke-Native([string]$FilePath, [string[]]$Arguments) {
  & $FilePath @Arguments
  if ($LASTEXITCODE -ne 0) {
    throw "$FilePath $($Arguments -join ' ') が失敗しました（終了コード $LASTEXITCODE）"
  }
}

function Get-PidFile([string]$Name) { Join-Path $StateDir "$Name.pid" }
function Get-LogFile([string]$Name) { Join-Path $StateDir "$Name.log" }
function Get-ErrorLogFile([string]$Name) { Join-Path $StateDir "$Name.err.log" }

# 対象のファイルがない、または比べるフォルダ・ファイルのどれかが対象より新しいときに真を返す
function Test-Outdated([string]$Target, [string[]]$Sources) {
  if (-not (Test-Path $Target)) { return $true }
  $targetTime = (Get-Item $Target).LastWriteTimeUtc
  foreach ($source in $Sources) {
    $newer = Get-ChildItem $source -Recurse -File -ErrorAction SilentlyContinue |
      Where-Object { $_.LastWriteTimeUtc -gt $targetTime } |
      Select-Object -First 1
    if ($newer) { return $true }
  }
  return $false
}

function Install-NodeModules {
  $marker = Join-Path $Root 'node_modules\.package-lock.json'
  if (-not (Test-Outdated $marker @((Join-Path $Root 'package-lock.json')))) { return }
  # 動いている画面（Vite）が node_modules のファイル（esbuild などの実行ファイル）を開いていると、
  # npm install が置き換えに失敗する。起動中は入れ直さない
  if (Get-RunningProcess 'frontend') {
    Write-Host 'frontend が起動中のため、npm install を行いません。反映するときは scripts\dev.ps1 restart を使ってください。' -ForegroundColor Yellow
    return
  }
  Write-Step 'npm install（ライブラリのビルドも行います）'
  Push-Location $Root
  try { Invoke-Native 'npm.cmd' @('install') } finally { Pop-Location }
}

# ビッグエンディアンの 4 バイトの符号なし整数を読む
function Read-UInt32BigEndian([byte[]]$Bytes, [int]$Offset) {
  return ([int64]$Bytes[$Offset] -shl 24) + ([int64]$Bytes[$Offset + 1] -shl 16) +
    ([int64]$Bytes[$Offset + 2] -shl 8) + [int64]$Bytes[$Offset + 3]
}

# TTF の表の一覧（ファイルの先頭）を読み、どの表もファイルの中に収まっているかを確かめる。
# 取得が途中で切れたファイルは、後ろの表がファイルからはみ出すので見分けられる
# （作例のサーバの FontFiles.isComplete と同じ確かめ方。サーバを作る前に書体を取得するので共有できない。直すときは両方を直す）
function Test-FontFile([string]$Path) {
  if (-not (Test-Path -LiteralPath $Path)) { return $false }
  $stream = [System.IO.File]::OpenRead($Path)
  try {
    $header = New-Object byte[] 12
    if ($stream.Read($header, 0, $header.Length) -ne $header.Length) { return $false }
    $tableCount = $header[4] * 256 + $header[5]
    if ($tableCount -eq 0) { return $false }
    $records = New-Object byte[] (16 * $tableCount)
    if ($stream.Read($records, 0, $records.Length) -ne $records.Length) { return $false }
    for ($index = 0; $index -lt $tableCount; $index++) {
      $offset = Read-UInt32BigEndian $records ($index * 16 + 8)
      $length = Read-UInt32BigEndian $records ($index * 16 + 12)
      if ($offset + $length -gt $stream.Length) { return $false }
    }
    return $true
  } finally {
    $stream.Dispose()
  }
}

# 書体を取得する。一時的な名前で受け取り、確かめてから名前を変える。取得が途中で失敗しても、切れた
# ファイルが書体の名前で残らないようにするため（残ると、次の起動で取得済みとみなして飛ばしてしまう）
function Get-Fonts {
  foreach ($entry in $FontEntries) {
    foreach ($weight in @('Regular', 'Bold')) {
      $file = Join-Path $FontsDir ('{0}-{1}.ttf' -f (Split-Path -Leaf $entry), $weight)
      if (Test-FontFile $file) { continue }
      Write-Step "書体を取得: $(Split-Path -Leaf $file)"
      New-Item -ItemType Directory -Force $FontsDir | Out-Null
      $partial = "$file.download"
      try {
        Invoke-WebRequest -UseBasicParsing -Uri "$FontBaseUrl/$entry-$weight.ttf" -OutFile $partial
        if (-not (Test-FontFile $partial)) { throw "取得した書体のファイルが壊れています: $(Split-Path -Leaf $file)" }
        Move-Item -LiteralPath $partial -Destination $file -Force
      } finally {
        Remove-Item -LiteralPath $partial -Force -ErrorAction SilentlyContinue
      }
    }
  }
}

function Build-Backend {
  $sources = @(
    (Join-Path $Root 'pom.xml'),
    (Join-Path $Root 'packages\pdfbox\pom.xml'),
    (Join-Path $Root 'packages\pdfbox\src\main'),
    (Join-Path $Root 'packages\print\pom.xml'),
    (Join-Path $Root 'packages\print\src\main'),
    (Join-Path $BackendDir 'pom.xml'),
    (Join-Path $BackendDir 'src\main')
  )
  if (-not $Rebuild -and -not (Test-Outdated $BackendJar $sources)) { return }
  Write-Step 'mvn install -DskipTests（Java のライブラリとサーバを作ります）'
  Invoke-Native 'mvn.cmd' @('-q', '-f', (Join-Path $Root 'pom.xml'), 'install', '-DskipTests')
}

# プロセスの起動時刻を、PID ファイルに書く形（UTC の Ticks の文字列）で返す。読めなければ $null。
# 時刻の書式や地域の設定に左右されずに読み戻して比べられるように、整数にしている。
function Get-StartTicks($Process) {
  try {
    return [string]$Process.StartTime.ToUniversalTime().Ticks
  } catch {
    # 終了したプロセスや、権限のない別のユーザーのプロセスは、起動時刻を読めない
    return $null
  }
}

# PID ファイル（1行目がプロセス番号、2行目が起動時刻）のプロセスが、このスクリプトで起動したものなら返す
function Get-RunningProcess([string]$Name) {
  $pidFile = Get-PidFile $Name
  if (-not (Test-Path $pidFile)) { return $null }
  $lines = @(Get-Content $pidFile -TotalCount 2)
  $processId = 0
  if ($lines.Count -ge 2 -and $lines[1] -and [int]::TryParse($lines[0], [ref]$processId)) {
    $process = Get-Process -Id $processId -ErrorAction SilentlyContinue
    # プロセス番号は使い回される。同じ番号の別の node や java を止めないように、種類と起動時刻の
    # 両方が同じときだけ、このスクリプトが起動したものとみなす
    if ($process -and $process.ProcessName -eq $Services[$Name].ProcessName -and
      (Get-StartTicks $process) -eq $lines[1]) {
      return $process
    }
  }
  # 終了したか別のプロセスに番号が使い回された。起動時刻のない古い PID ファイルも、同じプロセスか
  # 確かめられないので同じ扱いにする
  Remove-Item $pidFile -Force
  return $null
}

function Get-PortOwner([int]$Port) {
  $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue |
    Select-Object -First 1
  if (-not $connection) { return $null }
  return Get-Process -Id $connection.OwningProcess -ErrorAction SilentlyContinue
}

# 起動するかを決める。このスクリプトで起動済みなら知らせて $false を返し、別のプロセスがポートを使って
# いれば止める。書体の取得やビルドより前に呼ぶ。動いているサーバが開いている jar を mvn install で
# 書き換えようとして失敗しないように、また、作り直しても動いているものには反映されないため
function Test-NeedsStart([string]$Name) {
  if (Get-RunningProcess $Name) {
    $message = '{0} は起動済みです。用意や作り直しはしません。変更を反映するときは scripts\dev.ps1 restart（作り直すときは restart -Rebuild）を使ってください。'
    Write-Host ($message -f $Name) -ForegroundColor Yellow
    return $false
  }
  $port = $Services[$Name].Port
  $owner = Get-PortOwner $port
  if ($owner) {
    throw "ポート $port は別のプロセスが使っています（$($owner.ProcessName)、PID $($owner.Id)）。"
  }
  return $true
}

# Test-NeedsStart で起動すると決めてから呼ぶ
function Start-DevService([string]$Name, [string]$FilePath, [string[]]$Arguments, [string]$WorkDir) {
  $port = $Services[$Name].Port
  Write-Step "$Name を起動（ポート $port）"
  $process = Start-Process -FilePath $FilePath -ArgumentList $Arguments -WorkingDirectory $WorkDir `
    -RedirectStandardOutput (Get-LogFile $Name) -RedirectStandardError (Get-ErrorLogFile $Name) `
    -WindowStyle Hidden -PassThru
  # 起動時刻も残し、止めるときに番号と時刻の両方で同じプロセスかを確かめる（Get-RunningProcess）
  Set-Content -Path (Get-PidFile $Name) -Value @($process.Id, (Get-StartTicks $process)) -Encoding ascii
}

function Show-LogTail([string]$Name) {
  foreach ($file in @((Get-LogFile $Name), (Get-ErrorLogFile $Name))) {
    if (-not (Test-Path $file) -or (Get-Item $file).Length -eq 0) { continue }
    Write-Host "--- $file" -ForegroundColor DarkGray
    Get-Content $file -Tail $LogTailLines -Encoding UTF8
  }
}

function Wait-Ready([string]$Name) {
  $deadline = (Get-Date).AddSeconds($ReadyTimeoutSeconds)
  while ((Get-Date) -lt $deadline) {
    if (-not (Get-RunningProcess $Name)) {
      Show-LogTail $Name
      throw "$Name が起動中に終了しました。上のログを確認してください。"
    }
    try {
      Invoke-WebRequest -UseBasicParsing -Uri $Services[$Name].ReadyUrl -TimeoutSec 2 | Out-Null
      Write-Host "$Name の準備ができました。" -ForegroundColor Green
      return
    } catch {
      Start-Sleep -Milliseconds 500
    }
  }
  Show-LogTail $Name
  throw "$Name が $ReadyTimeoutSeconds 秒以内に応答しませんでした。"
}

function Start-Backend {
  if (-not (Test-NeedsStart 'backend')) { return }
  Assert-Command 'java' 'Java 21 以上を入れるか、-FrontendOnly で画面だけを起動してください。'
  Assert-Command 'mvn.cmd' 'Maven を入れるか、-FrontendOnly で画面だけを起動してください。'
  Get-Fonts
  Build-Backend
  Start-DevService 'backend' 'java' @('-jar', ('"{0}"' -f $BackendJar)) $BackendDir
}

function Start-Frontend {
  if (-not (Test-NeedsStart 'frontend')) { return }
  # npm を経由せずに node で Vite を直接動かす。止めるときに子プロセスが残らないようにするため。
  $vite = Join-Path $Root 'node_modules\vite\bin\vite.js'
  $arguments = @(('"{0}"' -f $vite), '--port', $Services.frontend.Port, '--strictPort')
  $workDir = Join-Path $Root 'examples\business-app\frontend'
  Start-DevService 'frontend' 'node' $arguments $workDir
}

function Start-All {
  Assert-Command 'node' 'Node.js 22 以上を入れてください。'
  New-Item -ItemType Directory -Force $StateDir | Out-Null
  Install-NodeModules
  if (-not $FrontendOnly) { Start-Backend }
  Start-Frontend
  if (-not $FrontendOnly) { Wait-Ready 'backend' }
  Wait-Ready 'frontend'
  $url = 'http://localhost:{0}/' -f $Services.frontend.Port
  Write-Host ''
  Write-Host "起動しました: $url" -ForegroundColor Green
  Write-Host '止めるときは dev-stop.cmd（または scripts\dev.ps1 stop）を実行してください。'
  if (-not $NoBrowser) { Start-Process $url }
}

function Stop-All {
  foreach ($name in $Services.Keys) {
    $process = Get-RunningProcess $name
    if (-not $process) {
      Write-Host "$name は動いていません。"
      continue
    }
    Write-Step "$name を停止（PID $($process.Id)）"
    # 子プロセスもまとめて止める
    & taskkill.exe /PID $process.Id /T /F | Out-Null
    Remove-Item (Get-PidFile $name) -Force -ErrorAction SilentlyContinue
  }
  foreach ($name in $Services.Keys) {
    $owner = Get-PortOwner $Services[$name].Port
    if ($owner) {
      $message = 'ポート {0} はまだ使われています（{1}、PID {2}）。このスクリプトで起動したものではありません。'
      Write-Host ($message -f $Services[$name].Port, $owner.ProcessName, $owner.Id) -ForegroundColor Yellow
    }
  }
}

function Show-Status {
  foreach ($name in $Services.Keys) {
    $process = Get-RunningProcess $name
    $port = $Services[$name].Port
    if ($process) {
      Write-Host ('{0,-9} 起動中  PID {1,-6} http://localhost:{2}/' -f $name, $process.Id, $port) -ForegroundColor Green
    } else {
      Write-Host ('{0,-9} 停止中' -f $name)
    }
  }
}

try {
  switch ($Command) {
    'start' { Start-All }
    'stop' { Stop-All }
    'restart' { Stop-All; Start-All }
    'status' { Show-Status }
    'logs' { foreach ($name in $Services.Keys) { Show-LogTail $name } }
  }
} catch {
  Write-Host "エラー: $($_.Exception.Message)" -ForegroundColor Red
  exit 1
}
