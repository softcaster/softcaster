# Festivita' dei calendari EUR, USD e CAD per gli anni $From-$To, calcolate con le regole
# (Pasqua, lunedi' n-esimi, spostamenti dal fine settimana). Genera uno script SQL che
# sostituisce le festivita' di quegli anni e quelle valide ogni anno (holiday_year NULL);
# gli anni precedenti restano (servono ai ricalcoli a date passate).
# Esempio: .\ddl\gen_holidays.ps1 -Out ddl\refresh_holidays.sql -From 2031 -To 2035
param([string]$Out, [int]$From = 2026, [int]$To = 2030)

function Easter([int]$y) {
    # algoritmo di Meeus/Jones/Butcher (calendario gregoriano)
    $a = $y % 19; $b = [math]::Floor($y / 100); $c = $y % 100
    $d = [math]::Floor($b / 4); $e = $b % 4; $f = [math]::Floor(($b + 8) / 25)
    $g = [math]::Floor(($b - $f + 1) / 3); $h = (19 * $a + $b - $d - $g + 15) % 30
    $i = [math]::Floor($c / 4); $k = $c % 4; $l = (32 + 2 * $e + 2 * $i - $h - $k) % 7
    $m = [math]::Floor(($a + 11 * $h + 22 * $l) / 451)
    $month = [math]::Floor(($h + $l - 7 * $m + 114) / 31); $day = (($h + $l - 7 * $m + 114) % 31) + 1
    return Get-Date -Year $y -Month $month -Day $day -Hour 0 -Minute 0 -Second 0 -Millisecond 0
}
function D([int]$y, [int]$m, [int]$d) { Get-Date -Year $y -Month $m -Day $d -Hour 0 -Minute 0 -Second 0 -Millisecond 0 }
# n-esimo giorno della settimana del mese (n = -1: ultimo)
function NthDow([int]$y, [int]$m, [DayOfWeek]$dow, [int]$n) {
    if ($n -gt 0) {
        $x = D $y $m 1; while ($x.DayOfWeek -ne $dow) { $x = $x.AddDays(1) }; return $x.AddDays(7 * ($n - 1))
    }
    $x = (D $y $m 1).AddMonths(1).AddDays(-1); while ($x.DayOfWeek -ne $dow) { $x = $x.AddDays(-1) }; return $x
}
# Stati Uniti: sabato -> venerdi', domenica -> lunedi' (Capodanno di sabato non si sposta)
function UsObs($x, [bool]$saturdayToFriday = $true) {
    if ($x.DayOfWeek -eq 'Sunday') { return $x.AddDays(1) }
    if ($x.DayOfWeek -eq 'Saturday' -and $saturdayToFriday) { return $x.AddDays(-1) }
    return $x
}
# Canada: sabato o domenica -> lunedi' seguente
function CaObs($x) {
    if ($x.DayOfWeek -eq 'Saturday') { return $x.AddDays(2) }
    if ($x.DayOfWeek -eq 'Sunday') { return $x.AddDays(1) }
    return $x
}

$rows = New-Object System.Collections.Generic.List[string]
$fixedDays = @{}   # calendario -> giorni "g-m" delle date fisse

function Row([string]$cal, [int]$d, [int]$m, [string]$y, [string]$desc) {
    $rows.Add("    ('$cal', $d, $m, $y, '$($desc.Replace("'", "''"))')")
}
# data fissa: una riga senza anno, vale tutti gli anni (nel fine settimana e' innocua)
function Fixed([string]$cal, [int]$d, [int]$m, [string]$desc) {
    if (-not $fixedDays.ContainsKey($cal)) { $fixedDays[$cal] = @() }
    $fixedDays[$cal] += "$d-$m"
    Row $cal $d $m 'NULL' $desc
}
# festa mobile: una riga per anno (se non cade nel fine settimana)
function Moving([string]$cal, $date, [string]$desc) {
    if ($date.DayOfWeek -eq 'Saturday' -or $date.DayOfWeek -eq 'Sunday') { return }
    Row $cal $date.Day $date.Month "$($date.Year)" $desc
}
# recupero di una data fissa caduta nel fine settimana: riga dell'anno solo se si sposta
# su un giorno che non e' gia' festivo ogni anno
function Observed([string]$cal, $date, $orig, [string]$desc) {
    if ($date -eq $orig) { return }
    if ($date.DayOfWeek -eq 'Saturday' -or $date.DayOfWeek -eq 'Sunday') { return }
    if ($fixedDays[$cal] -contains "$($date.Day)-$($date.Month)") { return }
    Row $cal $date.Day $date.Month "$($date.Year)" "$desc (observed)"
}

# date fisse, valide tutti gli anni
Fixed 'EUR' 1 1 'New Year Day'; Fixed 'EUR' 1 5 'Labor Day'; Fixed 'EUR' 25 12 'Christmas Day'; Fixed 'EUR' 26 12 'Christmas Holiday'
Fixed 'USD' 1 1 'New Year Day'; Fixed 'USD' 19 6 'Juneteenth National Independence Day'; Fixed 'USD' 4 7 'Independence Day'
Fixed 'USD' 11 11 'Veterans Day'; Fixed 'USD' 25 12 'Christmas Day'
Fixed 'CAD' 1 1 "New year's day"; Fixed 'CAD' 1 7 'Canada day'; Fixed 'CAD' 30 9 'Truth and reconciliation day'
Fixed 'CAD' 11 11 'Remembrance day'; Fixed 'CAD' 25 12 'Christmas day'; Fixed 'CAD' 26 12 'Boxing day'

for ($y = $From; $y -le $To; $y++) {
    $e = Easter $y
    # EUR (TARGET): le date fisse non si spostano
    Moving 'EUR' $e.AddDays(-2) 'Good Friday'
    Moving 'EUR' $e.AddDays(1) 'Easter Monday'

    # USD
    $x = D $y 1 1; Observed 'USD' (UsObs $x $false) $x 'New Year Day'
    Moving 'USD' (NthDow $y 1 Monday 3) 'Martin Luther King Jr. Day'
    Moving 'USD' (NthDow $y 2 Monday 3) 'Presidents Day'
    Moving 'USD' $e.AddDays(-2) 'Good Friday'
    Moving 'USD' (NthDow $y 5 Monday -1) 'Memorial Day'
    $x = D $y 6 19; Observed 'USD' (UsObs $x) $x 'Juneteenth National Independence Day'
    $x = D $y 7 4; Observed 'USD' (UsObs $x) $x 'Independence Day'
    Moving 'USD' (NthDow $y 9 Monday 1) 'Labor Day'
    Moving 'USD' (NthDow $y 10 Monday 2) 'Columbus Day'
    $x = D $y 11 11; Observed 'USD' (UsObs $x) $x 'Veterans Day'
    Moving 'USD' (NthDow $y 11 Thursday 4) 'Thanksgiving'
    $x = D $y 12 25; Observed 'USD' (UsObs $x) $x 'Christmas Day'

    # CAD
    $x = D $y 1 1; Observed 'CAD' (CaObs $x) $x "New year's day"
    Moving 'CAD' (NthDow $y 2 Monday 3) 'Family day'
    Moving 'CAD' $e.AddDays(-2) 'Good friday'
    $v = D $y 5 24; while ($v.DayOfWeek -ne 'Monday') { $v = $v.AddDays(-1) }   # lunedi' prima del 25 maggio
    Moving 'CAD' $v 'Victoria day'
    $x = D $y 7 1; Observed 'CAD' (CaObs $x) $x 'Canada day'
    Moving 'CAD' (NthDow $y 8 Monday 1) 'Civic holiday'
    Moving 'CAD' (NthDow $y 9 Monday 1) 'Labour day'
    $x = D $y 9 30; Observed 'CAD' (CaObs $x) $x 'Truth and reconciliation day'
    Moving 'CAD' (NthDow $y 10 Monday 2) 'Thanksgiving day'
    $x = D $y 11 11; Observed 'CAD' (CaObs $x) $x 'Remembrance day'
    # Natale e Santo Stefano: se cadono nel fine settimana si recuperano nei primi giorni lavorativi seguenti
    $xmas = D $y 12 25; $box = D $y 12 26
    $taken = @()
    foreach ($h in @(@($xmas, 'Christmas day'), @($box, 'Boxing day'))) {
        $t = $h[0]
        if ($t.DayOfWeek -eq 'Saturday' -or $t.DayOfWeek -eq 'Sunday' -or $taken -contains $t) {
            $t = $box; while ($t.DayOfWeek -eq 'Saturday' -or $t.DayOfWeek -eq 'Sunday' -or $taken -contains $t) { $t = $t.AddDays(1) }
        }
        $taken += $t
        Observed 'CAD' $t $h[0] $h[1]
    }
}

$header = @"
-- Festivita' EUR, USD, CAD per $From-$To (generato da ddl\gen_holidays.ps1).
-- holiday_year NULL = ogni anno (date fisse; nel fine settimana sono gia' non lavorative).
-- Con l'anno: feste mobili e recuperi (observed) delle date fisse cadute nel fine settimana.
--   EUR (TARGET): 1/1, 1/5, 25/12, 26/12 ogni anno; Venerdi' Santo e Lunedi' di Pasqua per anno
--   USD: festivita' federali/mercato obbligazionario; sabato -> venerdi', domenica -> lunedi'
--        (Capodanno di sabato non si sposta, come NYSE e SIFMA)
--   CAD: sabato o domenica -> lunedi' seguente; Natale e Boxing Day ai primi giorni lavorativi

BEGIN;

DELETE FROM public.holiday
 WHERE calendar IN (SELECT id_calendar FROM public.calendar WHERE code IN ('EUR', 'USD', 'CAD'))
   AND (holiday_year IS NULL OR holiday_year BETWEEN $From AND $To);

INSERT INTO public.holiday (id_holiday, calendar, holiday_day, holiday_month, holiday_year, description)
SELECT nextval('public.holiday_s'), c.id_calendar, h.d, h.m, h.y, h.description
  FROM (VALUES
"@
$footer = @"
     ) AS h(cal, d, m, y, description)
  JOIN public.calendar c ON c.code = h.cal
 ORDER BY c.id_calendar, h.y NULLS FIRST, h.m, h.d;

COMMIT;
"@
[IO.File]::WriteAllText($Out, $header + "`r`n" + ($rows -join ",`r`n") + "`r`n" + $footer + "`r`n", (New-Object System.Text.UTF8Encoding($false)))
"rows: $($rows.Count)"