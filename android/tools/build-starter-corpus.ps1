# Builds the starter training data bundled in the app (app/src/main/assets/starter_corpus.tsv):
#   - spam: the maintainer's real samples from samples/*.xml (SMS + MMS text), anonymized
#   - spam: tools/starter/spam-extra.txt (written for Squelch)
#   - ham:  tools/starter/ham.txt (written for Squelch)
# The output is committed and public, so every sample is anonymized: the recipient's name, street
# address, town, and employer are replaced, and link paths (which can carry per-recipient tracking
# ids) are cut back to the domain.
#
#   powershell -File android\tools\build-starter-corpus.ps1 -Redact First,Last -Address "123 Your St" -Places YourTown,NearbyTown -Employer "Your Employer Inc",YourEmployer
param(
    [string]$Xml = (Get-ChildItem "$PSScriptRoot\..\..\samples\*.xml" | Sort-Object LastWriteTime | Select-Object -Last 1).FullName,
    [string[]]$Redact = @(),     # recipient's names -> "friend"
    [string[]]$Address = @(),    # street addresses  -> "123 Main St"
    [string[]]$Places = @(),     # home town etc.    -> "Springfield"
    [string[]]$Employer = @()    # employer          -> "Acme Electronics"
)
$ErrorActionPreference = 'Stop'
# "powershell -File" passes "a,b" as one string; split so every name is handled on its own.
$Redact = @($Redact -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$Address = @($Address -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$Places = @($Places -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$Employer = @($Employer -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })

function Clean([string]$text) {
    $t = $text -replace '[\t\r\n]+', ' '
    foreach ($a in $Address) { $t = $t -replace [regex]::Escape($a), '123 Main St' }
    foreach ($e in $Employer) { $t = $t -replace [regex]::Escape($e), 'Acme Electronics' }
    foreach ($n in $Redact) { $t = $t -replace "(?i)\b$([regex]::Escape($n))\b", 'friend' }
    $t = $t -replace '(?i)\bfriend friend\b', 'friend'
    # Not word-bounded: towns also appear inside campaign domains like "jonesforspringfield.com".
    foreach ($p in $Places) { $t = $t -replace "(?i)$([regex]::Escape($p))", 'Springfield' }
    # Keep only the domain of each link.
    $t = [regex]::Replace($t, '(?i)\b((?:https?://)?(?:[a-z0-9-]+\.)+[a-z]{2,})(/[^\s]*)?', '$1/x')
    ($t -replace '\s{2,}', ' ').Trim()
}

$rows = New-Object System.Collections.Generic.List[string]
$seen = @{}
function Add-Row([string]$label, [string]$sender, [string]$text) {
    if (-not $text -or $seen.ContainsKey($text)) { return }
    $seen[$text] = $true
    $rows.Add("$label`t$sender`t$text")
}

[xml]$doc = Get-Content -Raw -Encoding UTF8 $Xml
foreach ($m in @($doc.smses.sms)) { if ($m.type -eq '1' -and $m.body) { Add-Row 'spam' $m.address (Clean $m.body) } }
foreach ($m in @($doc.smses.mms)) {
    $body = (@($m.parts.part) | Where-Object { $_.ct -eq 'text/plain' -and $_.text -ne 'null' } | ForEach-Object { $_.text }) -join ' '
    $body = $body -replace '\s+null$', ''
    if ($body) { Add-Row 'spam' $m.address (Clean $body) }
}
$fromSamples = $rows.Count

foreach ($line in Get-Content -Encoding UTF8 "$PSScriptRoot\starter\spam-extra.txt") { if ($line -and -not $line.StartsWith('#')) { Add-Row 'spam' '' $line.Trim() } }
foreach ($line in Get-Content -Encoding UTF8 "$PSScriptRoot\starter\ham.txt") { if ($line -and -not $line.StartsWith('#')) { Add-Row 'ham' '' $line.Trim() } }

$out = "$PSScriptRoot\..\app\src\main\assets\starter_corpus.tsv"
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
$header = "# Squelch starter training data (label, sender, text). Public domain. Built by tools/build-starter-corpus.ps1"
[IO.File]::WriteAllLines($out, @($header) + $rows, (New-Object Text.UTF8Encoding($false)))

$spam = @($rows | Where-Object { $_.StartsWith('spam') }).Count
"Wrote $($rows.Count) messages ($spam spam incl. $fromSamples anonymized samples, $($rows.Count - $spam) ham) to $out"
# Only rows from the samples carry a sender; the hand-written ones contain no personal details.
$sampleRows = @($rows | Where-Object { $_.Split("`t")[1] })
foreach ($n in $Redact + $Address + $Employer + $Places) {
    if ($sampleRows | Select-String -Pattern ([regex]::Escape($n)) -Quiet) { throw "Anonymization failed: '$n' still present" }
}
