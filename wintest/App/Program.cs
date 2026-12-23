using System; using System.IO; using System.Threading; using Windows.Media; using Windows.Media.Playback; using Windows.Storage; using Windows.Storage.Streams;
var p = new MediaPlayer(); p.CommandManager.IsEnabled = false; var s = p.SystemMediaTransportControls;
s.IsEnabled = s.IsPlayEnabled = s.IsPauseEnabled = s.IsNextEnabled = s.IsPreviousEnabled = true; int nr = 0;
var log = new StreamWriter(args[1]) { AutoFlush = true };
void Zeige(bool cover) { var u = s.DisplayUpdater; u.Type = MediaPlaybackType.Music; u.MusicProperties.Title = "Lied " + nr; u.MusicProperties.Artist = "Test";
  if (cover) u.Thumbnail = RandomAccessStreamReference.CreateFromFile(StorageFile.GetFileFromPathAsync(Path.Combine(args[0], (nr % 2) + ".png")).AsTask().Result); u.Update(); log.WriteLine($"zeige {nr} cover={cover}"); }
s.ButtonPressed += (a, e) => { log.WriteLine("Knopf " + e.Button);
  if (e.Button == SystemMediaTransportControlsButton.Play) s.PlaybackStatus = MediaPlaybackStatus.Playing;
  if (e.Button == SystemMediaTransportControlsButton.Pause) s.PlaybackStatus = MediaPlaybackStatus.Paused;
  if (e.Button == SystemMediaTransportControlsButton.Next) { nr++; Zeige(false); new Thread(() => { Thread.Sleep(3500); Zeige(true); }).Start(); } };
s.PlaybackStatus = MediaPlaybackStatus.Playing; Zeige(true); Thread.Sleep(90000);
