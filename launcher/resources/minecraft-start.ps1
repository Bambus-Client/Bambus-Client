# Drückt im offiziellen Minecraft Launcher auf „Spielen“ und schließt ihn, sobald Minecraft da ist (Windows).
#
# Der Launcher hat keine Startoption dafür. Bambus nutzt deshalb die Bedienhilfen von Windows (MSAA), über die auch
# Vorlese-Programme Knöpfe finden und drücken: keine Mausbewegung, kein Zugriff auf Konto oder Passwort.
# Gedrückt wird genau einmal und nur, wenn das Bambus-Profil ausgewählt ist. Fragt der Launcher danach etwas
# (Hinweis zu veränderten Installationen), antwortet der Spieler selbst.
#
# Meldet je eine Zeile: GEDRUECKT, FRAGE, FERTIG, ZU (Launcher vorher geschlossen) oder ZEIT (nicht geklappt).
param(
	[Parameter(Mandatory = $true)][string] $Profil,
	[int] $Sekunden = 120,
	[string] $Namen = 'C''hoari|Chwarae|Chơi|Gioca|Graj|Grej|Gwari|Hrať|Hrát|Hugâh|Igraj|Imir|Joacă|Joca|Jogar|Jolastu|Jouer|Juga|Jugar|Játék|Logħob|Luaj|Ludar|Lude|Ludi|Maglaro|Main|Mängi|Māwiltīs|Oyna|Pelaa|Play|Pley|Reih|Schbieln|Set sail|Sgiuga|Speel|Speelen|Spela|Spelen|Speule|Speulen|Spiele|Spielen|Spil|Spila|Spill|Spille|Spillen|Spilä|Spuin|Spylje|Spæl|Spün|Spēlēt|Xogar|Xugar|Zuga|Žaisti|ʎɐꞁԀ|Παιχνίδι|Бавити|Грати|Гуляць|Играй|Играть|Играј|Ойнау|Оонньооһун|Тоглох|Уйнарға|Уйнау|Խաղալ|הפעל|العب|بازی کردن|खेलें|খেলুন|விளையாட|เล่น|ຫຼິ້ນ|プレイ|开始游戏|戲|開始遊戲|플레이'
)
$ErrorActionPreference = 'Stop'

Add-Type -ReferencedAssemblies Accessibility -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using Accessibility;

public static class McLauncher {
	delegate bool Besuch(IntPtr h, IntPtr l);
	[DllImport("user32.dll")] static extern bool EnumWindows(Besuch b, IntPtr l);
	[DllImport("user32.dll")] static extern bool EnumChildWindows(IntPtr h, Besuch b, IntPtr l);
	[DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassName(IntPtr h, StringBuilder s, int n);
	[DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
	[DllImport("user32.dll")] static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
	[DllImport("user32.dll")] static extern IntPtr SendMessageTimeout(IntPtr h, uint m, IntPtr w, IntPtr l, uint art, uint ms, out IntPtr r);
	[DllImport("oleacc.dll")] static extern int AccessibleObjectFromWindow(IntPtr h, uint id, ref Guid g, [MarshalAs(UnmanagedType.Interface)] out object o);
	[DllImport("oleacc.dll")] static extern int AccessibleChildren(IAccessible a, int ab, int n, [Out] object[] kinder, out int anzahl);

	const uint WM_CLOSE = 0x10, WM_GETOBJECT = 0x3D, OBJID_CLIENT = 0xFFFFFFFC;
	const int KNOPF = 43, KAESTCHEN = 44, AUSWAHL = 46, GESPERRT = 0x1, UNSICHTBAR = 0x8000, MAX_TEILE = 6000;

	static int teile;
	static bool profilDa;
	static long groesse;
	static IAccessible knopf;
	/** Fragt der Launcher gerade etwas mit einem Kästchen zum Ankreuzen? */
	public static bool Frage;

	static bool IstKlasse(IntPtr h, string klasse) {
		StringBuilder s = new StringBuilder(80);
		GetClassName(h, s, 80);
		return s.ToString() == klasse;
	}

	/** Alle sichtbaren Fenster dieser Klasse. */
	public static List<IntPtr> Fenster(string klasse) {
		List<IntPtr> l = new List<IntPtr>();
		EnumWindows(delegate(IntPtr h, IntPtr x) { if (IsWindowVisible(h) && IstKlasse(h, klasse)) l.Add(h); return true; }, IntPtr.Zero);
		return l;
	}

	public static void Schliesse(IntPtr h) {
		PostMessage(h, WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
	}

	/** Liest die Seite im Launcher; true = Bambus-Profil ausgewählt und „Spielen“ bereit. */
	public static bool Lies(IntPtr launcher, string profil, string[] namen) {
		teile = 0; profilDa = false; groesse = 0; knopf = null; Frage = false;
		Regex p = new Regex(Regex.Escape(profil) + @"(?! ?\d)", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);
		List<IntPtr> seiten = new List<IntPtr>();
		EnumChildWindows(launcher, delegate(IntPtr h, IntPtr x) { if (IstKlasse(h, "Chrome_WidgetWin_1")) seiten.Add(h); return true; }, IntPtr.Zero);
		foreach (IntPtr h in seiten) {
			IntPtr r;   // sagt der Seite, dass eine Bedienhilfe da ist – erst dann beschreibt sie ihre Knöpfe
			SendMessageTimeout(h, WM_GETOBJECT, IntPtr.Zero, (IntPtr) 1, 2, 2000, out r);
			Guid g = new Guid("618736e0-3c3d-11cf-810c-00aa00389b71");
			object o;
			if (AccessibleObjectFromWindow(h, OBJID_CLIENT, ref g, out o) >= 0) Gehe(o as IAccessible, 0, p, namen);
		}
		return profilDa && knopf != null;
	}

	public static void Druecke() {
		knopf.accDoDefaultAction(0);
	}

	static void Gehe(IAccessible a, int tiefe, Regex profil, string[] namen) {
		if (a == null || tiefe > 60 || ++teile > MAX_TEILE) return;
		string name = null;
		int rolle = 0, status = 0, kinder = 0;
		try { name = a.get_accName(0); } catch { }
		try { rolle = Convert.ToInt32(a.get_accRole(0)); } catch { }
		try { status = Convert.ToInt32(a.get_accState(0)); } catch { }
		if ((status & UNSICHTBAR) == 0) {
			if (rolle == KAESTCHEN) Frage = true;
			if (rolle == AUSWAHL) try { name += " " + a.get_accValue(0); } catch { }
			if (!string.IsNullOrEmpty(name)) {
				if (profil.IsMatch(name)) profilDa = true;
				if (rolle == KNOPF && (status & GESPERRT) == 0 && IstSpielen(name, namen)) Merke(a);
			}
		}
		try { kinder = a.accChildCount; } catch { }
		if (kinder <= 0) return;
		object[] k = new object[kinder];
		int n;
		if (AccessibleChildren(a, 0, kinder, k, out n) < 0) return;
		for (int i = 0; i < n; i++) Gehe(k[i] as IAccessible, tiefe + 1, profil, namen);
	}

	/** Der große Knopf zählt, nicht die kleinen in Listen. */
	static void Merke(IAccessible a) {
		int x, y, b, h;
		try { a.accLocation(out x, out y, out b, out h, 0); } catch { return; }
		if ((long) b * h <= groesse) return;
		groesse = (long) b * h;
		knopf = a;
	}

	static bool IstSpielen(string text, string[] namen) {
		text = text.Trim();
		if (Regex.IsMatch(text, "Bedrock|Dungeons|Legends", RegexOptions.IgnoreCase)) return false;
		foreach (string n in namen) {
			if (text.Length < n.Length || (text.Length > n.Length && char.IsLetter(text[n.Length]))) continue;
			if (string.Compare(text.Substring(0, n.Length), n, CultureInfo.InvariantCulture, CompareOptions.IgnoreCase | CompareOptions.IgnoreNonSpace) == 0) return true;
		}
		return false;
	}
}
'@

# Fenster von Minecraft, die seit dem Start dieses Skripts dazugekommen sind
function NeuesSpiel { [McLauncher]::Fenster('GLFW30') | Where-Object { $spieleVorher -notcontains $_ } }
function Melde($wort) { [Console]::Out.WriteLine($wort); [Console]::Out.Flush() }

$woerter = $Namen.Split('|')
$spieleVorher = [McLauncher]::Fenster('GLFW30')   # ein schon laufendes Minecraft zählt nicht
$ende = (Get-Date).AddSeconds($Sekunden)
$gesehen = $false
while ($true) {
	if ((Get-Date) -gt $ende) { Melde 'ZEIT'; exit 2 }
	if (NeuesSpiel) { break }   # der Spieler war schneller
	$fenster = [McLauncher]::Fenster('MCLWindow')
	if ($fenster.Count -gt 0) {
		$gesehen = $true
		if ([McLauncher]::Lies($fenster[0], $Profil, $woerter)) { [McLauncher]::Druecke(); break }
	} elseif ($gesehen) {
		Start-Sleep -Seconds 4   # beim eigenen Update schließt und öffnet er sich selbst
		if ([McLauncher]::Fenster('MCLWindow').Count -eq 0) { Melde 'ZU'; exit 1 }
	}
	Start-Sleep -Milliseconds 700
}
Melde 'GEDRUECKT'

# Beim ersten Mal lädt der Launcher noch Dateien, das kann dauern. Zu geht er erst, wenn das Spiel wirklich offen ist.
$ende = (Get-Date).AddMinutes(20)
$gefragt = $false
while ((Get-Date) -lt $ende) {
	Start-Sleep -Seconds 1
	$fenster = [McLauncher]::Fenster('MCLWindow')
	if ($fenster.Count -eq 0) { break }
	if (NeuesSpiel) {
		foreach ($f in $fenster) { [McLauncher]::Schliesse($f) }
		break
	}
	if (-not $gefragt) {
		[void] [McLauncher]::Lies($fenster[0], $Profil, $woerter)
		if ([McLauncher]::Frage) { $gefragt = $true; Melde 'FRAGE' }
	}
}
Melde 'FERTIG'
