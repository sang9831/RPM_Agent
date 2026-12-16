# 구글폼 응답 엑셀(docs/설문결과.xlsx)을 읽어 설문 리포트(docs/report.html)를 만듭니다.
# 사용법: powershell -File scripts/survey/build_report.ps1
param(
  [string]$Xlsx = (Join-Path $PSScriptRoot '..\..\docs\설문결과.xlsx'),
  [string]$Template = (Join-Path $PSScriptRoot 'report_template.html'),
  [string]$Out = (Join-Path $PSScriptRoot '..\..\docs\report.html')
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$z = [IO.Compression.ZipFile]::OpenRead((Resolve-Path $Xlsx).Path)
function Read-ZipText($name) {
  $e = $z.Entries | Where-Object FullName -eq $name
  if (-not $e) { throw "엑셀 안에 $name 이 없어요." }
  (New-Object IO.StreamReader($e.Open(), [Text.Encoding]::UTF8)).ReadToEnd()
}
try {
  [xml]$ss = Read-ZipText 'xl/sharedStrings.xml'
  [xml]$sh = Read-ZipText 'xl/worksheets/sheet1.xml'
} finally { $z.Dispose() }

$strings = @()
foreach ($si in $ss.sst.si) {
  $strings += (($si.SelectNodes('.//*[local-name()="t"]') | ForEach-Object { $_.InnerText }) -join '')
}
function Get-ColIndex($ref) {
  $n = 0
  foreach ($c in ($ref -replace '\d', '').ToCharArray()) { $n = $n * 26 + ([int][char]$c - 64) }
  $n - 1
}

$rows = New-Object System.Collections.Generic.List[object]
foreach ($r in $sh.worksheet.sheetData.row) {
  $row = @{}
  foreach ($c in $r.c) {
    if ($c.t -eq 's' -and $null -ne $c.v) { $val = $strings[[int]$c.v] }
    elseif ($c.t -eq 'inlineStr') { $val = $c.is.t }
    else { $val = $c.v }
    if ($null -ne $val -and "$val" -ne '') { $row["$(Get-ColIndex $c.r)"] = "$val" }
  }
  $rows.Add($row)
}
if ($rows.Count -lt 2) { throw '응답이 없어요.' }

$json = ($rows.ToArray() | ConvertTo-Json -Depth 4 -Compress)
$json = $json.Replace('</', '<\/')   # <script> 안에 넣어도 안전하게
$html = [IO.File]::ReadAllText((Resolve-Path $Template).Path, [Text.Encoding]::UTF8).Replace('/*DATA*/', $json)
$outFull = [IO.Path]::GetFullPath($Out)
[IO.File]::WriteAllText($outFull, $html, (New-Object Text.UTF8Encoding($false)))
"응답 $($rows.Count - 1)건으로 $outFull 를 만들었어요."
