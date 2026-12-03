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
function Add([string]$cal, $date, [string]$desc, $year, $orig = $null) {
    if ($date.DayOfWeek -eq 'Saturday' -or $date.DayOfWeek -eq 'Sunday') { return }   # fine settimana: gia' non lavorativo
    if ($orig -ne $null -and $date -ne $orig) { $desc = "$desc (observed)" }
    $y = if ($year -eq $null) { 'NULL' } else { "$($date.Year)" }
    $rows.Add("    ('$cal', $($date.Day), $($date.Month), $y, '$($desc.Replace("'", "''"))')")
}

# EUR (TARGET): date fisse senza spostamenti, valide tutti gli anni
foreach ($f in @(@(1, 1, 'New Year Day'), @(1, 5, 'Labor Day'), @(25, 12, 'Christmas Day'), @(26, 12, 'Christmas Holiday'))) {
    $rows.Add("    ('EUR', $($f[0]), $($f[1]), NULL, '$($f[2])')")
}
for ($y = $From; $y -le $To; $y++) {
    $e = Easter $y
    Add 'EUR' $e.AddDays(-2) 'Good Friday' $y
    Add 'EUR' $e.AddDays(1) 'Easter Monday' $y
}

for ($y = $From; $y -le $To; $y++) {
    $e = Easter $y
    # USD
    $x = D $y 1 1; Add 'USD' (UsObs $x $false) 'New Year Day' $y $x
    Add 'USD' (NthDow $y 1 Monday 3) 'Martin Luther King Jr. Day' $y
    Add 'USD' (NthDow $y 2 Monday 3) 'Presidents Day' $y
    Add 'USD' $e.AddDays(-2) 'Good Friday' $y
    Add 'USD' (NthDow $y 5 Monday -1) 'Memorial Day' $y
    $x = D $y 6 19; Add 'USD' (UsObs $x) 'Juneteenth National Independence Day' $y $x
    $x = D $y 7 4; Add 'USD' (UsObs $x) 'Independence Day' $y $x
    Add 'USD' (NthDow $y 9 Monday 1) 'Labor Day' $y
    Add 'USD' (NthDow $y 10 Monday 2) 'Columbus Day' $y
    $x = D $y 11 11; Add 'USD' (UsObs $x) 'Veterans Day' $y $x
    Add 'USD' (NthDow $y 11 Thursday 4) 'Thanksgiving' $y
    $x = D $y 12 25; Add 'USD' (UsObs $x) 'Christmas Day' $y $x

    # CAD
    $x = D $y 1 1; Add 'CAD' (CaObs $x) "New year's day" $y $x
    Add 'CAD' (NthDow $y 2 Monday 3) 'Family day' $y
    Add 'CAD' $e.AddDays(-2) 'Good friday' $y
    $v = D $y 5 24; while ($v.DayOfWeek -ne 'Monday') { $v = $v.AddDays(-1) }   # lunedi' prima del 25 maggio
    Add 'CAD' $v 'Victoria day' $y
    $x = D $y 7 1; Add 'CAD' (CaObs $x) 'Canada day' $y $x
    Add 'CAD' (NthDow $y 8 Monday 1) 'Civic holiday' $y
    Add 'CAD' (NthDow $y 9 Monday 1) 'Labour day' $y
    $x = D $y 9 30; Add 'CAD' (CaObs $x) 'Truth and reconciliation day' $y $x
    Add 'CAD' (NthDow $y 10 Monday 2) 'Thanksgiving day' $y
    $x = D $y 11 11; Add 'CAD' (CaObs $x) 'Remembrance day' $y $x
    # Natale e Santo Stefano: se cadono nel fine settimana si spostano ai primi giorni lavorativi seguenti
    $xmas = D $y 12 25; $box = D $y 12 26
    $free = @(); $d = $xmas
    foreach ($h in @(@($xmas, 'Christmas day'), @($box, 'Boxing day'))) {
        $t = $h[0]
        if ($t.DayOfWeek -eq 'Saturday' -or $t.DayOfWeek -eq 'Sunday' -or $free -contains $t) {
            $t = $box; while ($t.DayOfWeek -eq 'Saturday' -or $t.DayOfWeek -eq 'Sunday' -or $free -contains $t) { $t = $t.AddDays(1) }
        }
        $free += $t
        Add 'CAD' $t $h[1] $y $h[0]
    }
}

$header = @"
-- Festivita' EUR, USD, CAD per $From-$To (generato da ddl\gen_holidays.ps1).
-- holiday_year NULL = ogni anno (date fisse che non si spostano, TARGET).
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