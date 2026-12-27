$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding $false
$ausgabe = New-Object System.IO.StreamWriter ([Console]::OpenStandardOutput(), $utf8)
$ausgabe.AutoFlush = $true
$eingabe = New-Object System.IO.StreamReader ([Console]::OpenStandardInput(), $utf8)

function Schreibe($objekt) {
	$ausgabe.WriteLine(($objekt | ConvertTo-Json -Compress))
}

trap {
	try { Schreibe @{ fehler = "Musik-Skript: " + [string]$_.Exception.Message } } catch { }
	exit 1
}

Add-Type -AssemblyName System.Runtime.WindowsRuntime
Add-Type -AssemblyName System.Drawing
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamReference, Windows.Storage.Streams, ContentType = WindowsRuntime]

$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
	$_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]
function Warte($vorgang, [Type]$typ) {
	$aufgabe = $asTask.MakeGenericMethod($typ).Invoke($null, @($vorgang))
	if (-not $aufgabe.Wait(5000)) { throw 'Windows antwortet nicht' }
	$aufgabe.Result
}

$oeffne = [Windows.Storage.Streams.IRandomAccessStreamReference].GetMethod('OpenReadAsync')
$alsStrom = [System.IO.WindowsRuntimeStreamExtensions].GetMethods() | Where-Object {
	$_.Name -eq 'AsStreamForRead' -and $_.GetParameters().Count -eq 1
} | Select-Object -First 1
$coverFehler = ''

function Cover($eigenschaften) {
	try {
		if ($null -eq $eigenschaften.Thumbnail) { return '' }
		$strom = Warte ($oeffne.Invoke($eigenschaften.Thumbnail, @())) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
		$netStrom = $alsStrom.Invoke($null, @($strom))
		$daten = New-Object System.IO.MemoryStream
		$netStrom.CopyTo($daten)
		$netStrom.Dispose()
		if ($daten.Length -eq 0) { return '' }
		$daten.Position = 0
		$bild = [System.Drawing.Image]::FromStream($daten)
		$seite = [Math]::Min($bild.Width, $bild.Height)
		$klein = New-Object System.Drawing.Bitmap 128, 128
		$g = [System.Drawing.Graphics]::FromImage($klein)
		$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
		$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
		$ziel = New-Object System.Drawing.Rectangle 0, 0, 128, 128
		$g.DrawImage($bild, $ziel, [float](($bild.Width - $seite) / 2), [float](($bild.Height - $seite) / 2), [float]$seite, [float]$seite, [System.Drawing.GraphicsUnit]::Pixel)
		$speicher = New-Object System.IO.MemoryStream
		$klein.Save($speicher, [System.Drawing.Imaging.ImageFormat]::Png)
		$g.Dispose(); $klein.Dispose(); $bild.Dispose()
		return [Convert]::ToBase64String($speicher.ToArray())
	} catch {
		$grund = [string]$_.Exception.GetBaseException().Message
		if ($grund -ne $script:coverFehler) {
			$script:coverFehler = $grund
			Schreibe @{ hinweis = "Cover nicht lesbar: $grund" }
		}
		return ''
	}
}

$manager = Warte ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$spieltStatus = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionPlaybackStatus]::Playing
$nurSpotify = $false
$letzteApp = ''
$letztesLied = $null
$letztesCover = ''
$coverZeiten = 1, 2, 4, 8, 15
$coverNr = 0
$seitLied = [DateTime]::Now
$naechsteZeile = $eingabe.ReadLineAsync()
Schreibe @{ bereit = $true }

function Spielt($s) { $s.GetPlaybackInfo().PlaybackStatus -eq $spieltStatus }

function Sitzung {
	$alle = @($manager.GetSessions())
	if ($nurSpotify) { return $alle | Where-Object { $_.SourceAppUserModelId -match 'Spotify' } | Select-Object -First 1 }
	$aktuell = $manager.GetCurrentSession()
	if ($null -ne $aktuell -and (Spielt $aktuell)) { return $aktuell }
	$s = $alle | Where-Object { Spielt $_ } | Select-Object -First 1
	if ($null -eq $s) { $s = $alle | Where-Object { $_.SourceAppUserModelId -eq $letzteApp } | Select-Object -First 1 }
	if ($null -eq $s) { $s = $aktuell }
	$s
}

function Steuere($s, $befehl) {
	switch -regex ($befehl) {
		'^pause$' {
			$ok = if (Spielt $s) { Warte ($s.TryPauseAsync()) ([bool]) } else { Warte ($s.TryPlayAsync()) ([bool]) }
			if (-not $ok) { $null = Warte ($s.TryTogglePlayPauseAsync()) ([bool]) }
		}
		'^weiter$' { $null = Warte ($s.TrySkipNextAsync()) ([bool]) }
		'^zurueck$' { $null = Warte ($s.TrySkipPreviousAsync()) ([bool]) }
		'^springe ([0-9.]+)$' { $null = Warte ($s.TryChangePlaybackPositionAsync([long]([double]$Matches[1] * 10000000))) ([bool]) }
	}
}

while ($true) {
	while ($naechsteZeile.IsCompleted) {
		$befehl = $naechsteZeile.Result
		if ($null -eq $befehl) { exit }
		$befehl = $befehl.Trim()
		$naechsteZeile = $eingabe.ReadLineAsync()
		if ($befehl -eq 'modus spotify') { $nurSpotify = $true; $letztesLied = $null; continue }
		if ($befehl -eq 'modus alle') { $nurSpotify = $false; $letztesLied = $null; continue }
		try {
			$s = Sitzung
			if ($null -ne $s) { Steuere $s $befehl }
		} catch {
			Schreibe @{ hinweis = "Befehl $befehl ging nicht: " + [string]$_.Exception.GetBaseException().Message }
		}
	}

	try {
		$sitzung = Sitzung
		if ($null -eq $sitzung) {
			if ($null -ne $letztesLied) { Schreibe @{ leer = $true }; $letztesLied = $null }
		} else {
			$letzteApp = [string]$sitzung.SourceAppUserModelId
			$info = Warte ($sitzung.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
			$zeit = $sitzung.GetTimelineProperties()
			$spielt = Spielt $sitzung
			$dauer = ($zeit.EndTime - $zeit.StartTime).TotalSeconds
			$position = $zeit.Position.TotalSeconds
			if ($spielt -and $zeit.LastUpdatedTime.Year -gt 2000) {
				$position += ([DateTimeOffset]::Now - $zeit.LastUpdatedTime).TotalSeconds
			}
			if ($dauer -gt 0 -and $position -gt $dauer) { $position = $dauer }
			$lied = "$($info.Title)|$($info.Artist)|$letzteApp"
			$daten = @{
				titel = [string]$info.Title
				kuenstler = [string]$info.Artist
				album = [string]$info.AlbumTitle
				app = $letzteApp
				position = [Math]::Round($position, 1)
				dauer = [Math]::Round($dauer, 1)
				spielt = [bool]$spielt
			}
			if ($lied -ne $letztesLied) {
				$letztesLied = $lied
				$seitLied = [DateTime]::Now
				$coverNr = 0
				$letztesCover = Cover $info
				$daten.cover = $letztesCover
			} elseif ($coverNr -lt $coverZeiten.Count -and ([DateTime]::Now - $seitLied).TotalSeconds -ge $coverZeiten[$coverNr]) {
				$coverNr++
				$neu = Cover $info
				if ($neu -ne '' -and $neu -ne $letztesCover) {
					$letztesCover = $neu
					$daten.cover = $neu
				}
			}
			Schreibe $daten
		}
	} catch {
		Schreibe @{ fehler = [string]$_.Exception.GetBaseException().Message }
	}
	$null = $naechsteZeile.Wait(500)
}
