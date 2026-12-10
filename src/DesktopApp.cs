using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Data;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;

// Native WPF front end shared by the portable and single-file distributions.
public static class DesktopApp {
    public static void Run(string runtimeRoot, string dataRoot, string defaultDownloads) {
        Directory.CreateDirectory(dataRoot);
        FileStream instance;
        try {
            instance = new FileStream(Path.Combine(dataRoot, "desktop.lock"), FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.None);
        } catch (IOException) {
            MessageBox.Show("视频下载器已经打开，请切换到现有窗口。", "视频下载器", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        using (instance) {
            var application = new Application { ShutdownMode = ShutdownMode.OnMainWindowClose };
            var controller = new DesktopController(runtimeRoot, dataRoot, defaultDownloads);
            application.Run(controller.Window);
        }
    }
}

public static class DesktopEntry {
    [STAThread]
    public static int Main(string[] args) {
        try {
            string root = AppDomain.CurrentDomain.BaseDirectory;
            DesktopApp.Run(root, Path.Combine(root, "data"), Path.Combine(root, "Downloads"));
            return 0;
        } catch (Exception error) {
            MessageBox.Show(error.Message, "视频下载器启动失败", MessageBoxButton.OK, MessageBoxImage.Error);
            return 1;
        }
    }
}

public sealed class DesktopRecord : INotifyPropertyChanged {
    public string Id { get; set; }
    public string Url { get; set; }
    public string Title { get; set; }
    public string State { get; set; }
    public string Folder { get; set; }
    public string FilePath { get; set; }
    public string Created { get; set; }
    public int Quality { get; set; }
    public double Progress { get; set; }
    public string Detail { get; set; }
    public string Log { get; set; }
    public bool HasWatermark { get; set; }
    [ScriptIgnore] public bool CancellationRequested { get; set; }

    [ScriptIgnore] public bool IsActive { get { return State == "running" || State == "cancelling"; } }
    [ScriptIgnore] public bool IsResolving { get { return IsActive && Progress <= 0; } }
    [ScriptIgnore] public bool CanCancel { get { return State == "running" || State == "queued"; } }
    [ScriptIgnore] public bool CanRetry { get { return State == "failed" || State == "cancelled"; } }
    [ScriptIgnore] public bool CanOpen { get { return State == "completed" && !String.IsNullOrEmpty(FilePath); } }
    [ScriptIgnore] public string SourceLabel {
        get {
            Uri uri;
            string host = Uri.TryCreate(Url, UriKind.Absolute, out uri) ? uri.Host : Url;
            return host + "  ·  " + DesktopController.QualityLabels[Math.Max(0, Math.Min(Quality, DesktopController.QualityLabels.Length - 1))] + "  ·  " + Created;
        }
    }
    [ScriptIgnore] public string StateLabel {
        get {
            switch (State) {
                case "queued": return "等待下载";
                case "running": return Progress <= 0 ? "正在解析" : Math.Floor(Progress).ToString(CultureInfo.InvariantCulture) + "%";
                case "cancelling": return "正在取消";
                case "completed": return "已完成";
                case "cancelled": return "已取消";
                default: return "下载失败";
            }
        }
    }
    [ScriptIgnore] public string StateGlyph { get { return State == "completed" ? "\uE73E" : CanRetry ? "\uE783" : "\uE896"; } }
    [ScriptIgnore] public string StateBrush { get { return CanRetry ? "#A36335" : "#087F72"; } }
    [ScriptIgnore] public string StateBackground { get { return CanRetry ? "#FBF1E8" : "#EDF5F2"; } }
    public event PropertyChangedEventHandler PropertyChanged;
    public void Refresh() { var handler = PropertyChanged; if (handler != null) handler(this, new PropertyChangedEventArgs(String.Empty)); }
}

public sealed class DesktopSettings {
    public string Folder { get; set; }
    public int Quality { get; set; }
}

public sealed class DesktopController {
    internal static readonly string[] QualityLabels = { "最佳画质", "最高 4K / 2160p", "最高 2K / 1440p", "最高 1080p", "最高 720p", "最高 480p", "最高 360p" };
    static readonly string[] Resolutions = { "res", "res:2160", "res:1440", "res:1080", "res:720", "res:480", "res:360" };
    static readonly Regex Links = new Regex(@"https?://[^\s<>""“”]+", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    static readonly Regex ProgressPattern = new Regex(@"\[download\]\s+(\d+(?:\.\d+)?)%", RegexOptions.Compiled);
    static readonly Regex SpeedPattern = new Regex(@"\bat\s+([\d.]+\s*(?:KiB|MiB|GiB|KB|MB|GB|B)/s)(?:\s+ETA\s+(\S+))?", RegexOptions.Compiled);
    readonly JavaScriptSerializer json = new JavaScriptSerializer { MaxJsonLength = 32 * 1024 * 1024 };
    readonly string runtimeRoot;
    readonly string dataRoot;
    readonly ObservableCollection<DesktopRecord> tasks = new ObservableCollection<DesktopRecord>();
    readonly object processGate = new object();
    readonly ICollectionView view;
    readonly TextBox input;
    readonly ComboBox quality;
    readonly ListBox taskList;
    DesktopSettings settings;
    Process activeProcess;
    DesktopRecord activeTask;
    bool pumping;
    bool allowClose;
    bool closingAfterCancel;
    bool loaded;
    bool persistenceAvailable = true;
    string filter = "all";
    public Window Window { get; private set; }

    public DesktopController(string runtime, string data, string downloads) {
        runtimeRoot = runtime;
        dataRoot = data;
        using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("DesktopApp.xaml")) {
            if (stream == null) throw new FileNotFoundException("界面资源缺失，请重新构建下载器。");
            Window = (Window)XamlReader.Load(stream);
        }
        input = Find<TextBox>("LinkInput");
        quality = Find<ComboBox>("QualityChoice");
        taskList = Find<ListBox>("TaskList");
        Load(downloads);
        quality.ItemsSource = QualityLabels;
        quality.SelectedIndex = Math.Max(0, Math.Min(settings.Quality, QualityLabels.Length - 1));
        view = CollectionViewSource.GetDefaultView(tasks);
        view.Filter = MatchesFilter;
        taskList.ItemsSource = view;
        Find<TextBlock>("SavePath").Text = settings.Folder;
        Find<TextBlock>("SavePath").ToolTip = settings.Folder;
        input.TextChanged += delegate { Find<TextBlock>("InputHint").Visibility = input.Text.Length == 0 ? Visibility.Visible : Visibility.Collapsed; };
        input.GotKeyboardFocus += delegate { Find<Border>("InputBorder").BorderBrush = Brush("#087F72"); };
        input.LostKeyboardFocus += delegate { Find<Border>("InputBorder").BorderBrush = Brush("#E6ECEB"); };
        input.PreviewKeyDown += delegate(object sender, KeyEventArgs e) {
            if (e.Key == Key.Enter && (Keyboard.Modifiers & ModifierKeys.Control) != 0) { AddDownloads(); e.Handled = true; }
        };
        quality.SelectionChanged += delegate { if (loaded) { settings.Quality = quality.SelectedIndex; SaveSettings(); } };
        Find<Button>("StartButton").Click += delegate { AddDownloads(); };
        Find<Button>("PasteButton").Click += delegate {
            try {
                if (Clipboard.ContainsText()) { input.Text = Clipboard.GetText(); input.Focus(); input.CaretIndex = input.Text.Length; }
                else Notice("剪贴板中没有文字，请先复制视频链接。", false);
            } catch (System.Runtime.InteropServices.ExternalException) { Notice("剪贴板正被其他程序使用，请再点一次粘贴。", true); }
        };
        Find<Button>("ChooseFolder").Click += delegate { ChooseFolder(); };
        Find<Button>("OpenFolder").Click += delegate { OpenPath(settings.Folder, false); };
        foreach (string name in new[] { "NavAll", "NavActive", "NavCompleted", "NavFailed" }) {
            Find<Button>(name).Click += delegate(object sender, RoutedEventArgs e) { filter = (string)((Button)sender).Tag; Refresh(); };
        }
        taskList.AddHandler(Button.ClickEvent, new RoutedEventHandler(TaskAction));
        Window.Closing += OnClosing;
        loaded = true;
        Refresh();
    }

    T Find<T>(string name) where T : class { return Window.FindName(name) as T; }
    static Brush Brush(string value) { return (Brush)new BrushConverter().ConvertFromString(value); }

    void Load(string downloads) {
        settings = new DesktopSettings { Folder = downloads, Quality = 0 };
        try {
            string settingsPath = Path.Combine(dataRoot, "desktop-settings.json");
            if (File.Exists(settingsPath)) {
                settings = json.Deserialize<DesktopSettings>(File.ReadAllText(settingsPath, Encoding.UTF8));
                if (settings == null || String.IsNullOrWhiteSpace(settings.Folder)) throw new InvalidDataException("保存目录为空。");
            } else {
                string legacy = Path.Combine(dataRoot, "yt-dlg", "settings.json");
                if (File.Exists(legacy)) {
                    var old = json.Deserialize<Dictionary<string, object>>(File.ReadAllText(legacy, Encoding.UTF8));
                    object folder;
                    if (old.TryGetValue("save_path", out folder) && folder is string && !String.IsNullOrWhiteSpace((string)folder)) settings.Folder = (string)folder;
                    object command;
                    if (old.TryGetValue("cmd_args", out command) && command is string) {
                        var match = Regex.Match((string)command, @"(?:^|\s)-S\s+""?(res(?::\d+)?)");
                        int index = Array.IndexOf(Resolutions, match.Groups[1].Value);
                        if (index >= 0) settings.Quality = index;
                    }
                }
            }
            string historyPath = Path.Combine(dataRoot, "desktop-history.json");
            if (File.Exists(historyPath)) {
                var history = json.Deserialize<List<DesktopRecord>>(File.ReadAllText(historyPath, Encoding.UTF8));
                if (history != null) foreach (var item in history) {
                    if (item.State == "running" || item.State == "queued" || item.State == "cancelling") { item.State = "failed"; item.Detail = "上次下载已中断，可点击重试继续。"; }
                    tasks.Add(item);
                }
            }
        } catch (Exception error) {
            // Leave the original files untouched if they cannot be read.
            persistenceAvailable = false;
            if (settings == null || String.IsNullOrWhiteSpace(settings.Folder)) settings = new DesktopSettings { Folder = downloads, Quality = 0 };
            Notice("无法读取本地记录，本次不覆盖原文件。" + error.Message, true);
        }
    }

    void WriteJson(string name, object value) {
        if (!persistenceAvailable) return;
        try {
            string destination = Path.Combine(dataRoot, name);
            string temporary = destination + ".tmp";
            File.WriteAllText(temporary, json.Serialize(value), new UTF8Encoding(false));
            if (File.Exists(destination)) File.Replace(temporary, destination, null);
            else File.Move(temporary, destination);
        } catch (Exception error) { Notice("未能保存本地记录：" + error.Message, true); }
    }
    void SaveSettings() { WriteJson("desktop-settings.json", settings); }
    void SaveHistory() { WriteJson("desktop-history.json", tasks.ToList()); }

    bool MatchesFilter(object value) {
        var item = (DesktopRecord)value;
        return filter == "all" || (filter == "active" && (item.IsActive || item.State == "queued")) || (filter == "completed" && item.State == "completed") || (filter == "failed" && item.CanRetry);
    }

    void Refresh() {
        view.Refresh();
        Find<TextBlock>("CountAll").Text = tasks.Count.ToString();
        Find<TextBlock>("CountActive").Text = tasks.Count(t => t.IsActive || t.State == "queued").ToString();
        Find<TextBlock>("CountCompleted").Text = tasks.Count(t => t.State == "completed").ToString();
        Find<TextBlock>("CountFailed").Text = tasks.Count(t => t.CanRetry).ToString();
        foreach (string name in new[] { "NavAll", "NavActive", "NavCompleted", "NavFailed" }) {
            Button button = Find<Button>(name);
            bool selected = (string)button.Tag == filter;
            button.Background = selected ? Brush("#D9EBE5") : Brushes.Transparent;
            button.Foreground = selected ? Brush("#07685E") : Brush("#526965");
            button.FontWeight = selected ? FontWeights.SemiBold : FontWeights.Normal;
        }
        string heading = filter == "active" ? "进行中" : filter == "completed" ? "已完成" : filter == "failed" ? "未完成" : "全部下载";
        Find<TextBlock>("QueueHeading").Text = heading;
        int count = tasks.Count(t => MatchesFilter(t));
        Find<TextBlock>("QueueSummary").Text = count == 0 ? "" : count + " 个任务";
        Find<StackPanel>("EmptyState").Visibility = count == 0 ? Visibility.Visible : Visibility.Collapsed;
        Find<TextBlock>("EmptyTitle").Text = filter == "all" ? "从一个链接开始" : filter == "active" ? "当前没有正在下载的任务" : filter == "completed" ? "还没有已完成的下载" : "没有未完成的任务";
        Find<TextBlock>("EmptyDetail").Text = filter == "all" ? "下载进度与已保存的视频会显示在这里" : "在上方添加链接，或切换到全部下载查看记录";
    }

    void Notice(string message, bool error) { var notice = Find<TextBlock>("Notice"); notice.Text = message; notice.Foreground = Brush(error ? "#A36335" : "#687A78"); }

    void ChooseFolder() {
        using (var dialog = new System.Windows.Forms.FolderBrowserDialog { Description = "选择视频保存位置", SelectedPath = settings.Folder, ShowNewFolderButton = true }) {
            if (dialog.ShowDialog() != System.Windows.Forms.DialogResult.OK) return;
            settings.Folder = dialog.SelectedPath;
            Find<TextBlock>("SavePath").Text = settings.Folder;
            Find<TextBlock>("SavePath").ToolTip = settings.Folder;
            SaveSettings();
            Notice("保存位置已更新，新加入的任务将使用此目录。", false);
        }
    }

    void AddDownloads() {
        if (closingAfterCancel) return;
        var urls = Links.Matches(input.Text).Cast<Match>().Select(m => m.Value.TrimEnd('.', ',', ';', '!', '?', '，', '。', '；', '！', '？', '）', ')', ']', '】', '、')).Distinct().ToList();
        urls = urls.Where(url => { Uri parsed; return Uri.TryCreate(url, UriKind.Absolute, out parsed) && (parsed.Scheme == "http" || parsed.Scheme == "https") && !String.IsNullOrEmpty(parsed.Host); }).ToList();
        if (urls.Count == 0) { Notice("没有找到视频链接，请粘贴以 http 或 https 开头的网址。", true); input.Focus(); return; }
        if (!File.Exists(Path.Combine(runtimeRoot, "tools", "yt-dlp.exe"))) { Notice("下载组件缺失，请重新解压完整软件包。", true); return; }
        try { Directory.CreateDirectory(settings.Folder); }
        catch (Exception error) { Notice("保存目录不可用：" + error.Message, true); return; }
        int added = 0;
        foreach (string url in urls) {
            if (tasks.Any(t => t.Url == url && (t.IsActive || t.State == "queued"))) continue;
            tasks.Add(new DesktopRecord {
                Id = Guid.NewGuid().ToString("N"), Url = url, Title = new Uri(url).Host,
                State = "queued", Folder = settings.Folder, FilePath = "", Quality = quality.SelectedIndex,
                Created = DateTime.Now.ToString("MM-dd HH:mm"), Detail = "等待前面的任务完成", Log = ""
            });
            added++;
        }
        if (added == 0) { Notice("这些链接已经在下载队列中。", false); return; }
        input.Clear();
        filter = "all";
        settings.Quality = quality.SelectedIndex;
        SaveSettings(); SaveHistory(); Refresh();
        Notice("已加入 " + added + " 个下载任务。可以继续添加链接。", false);
        Pump();
    }

    async void Pump() {
        if (pumping) return;
        pumping = true;
        try {
            DesktopRecord item;
            while ((item = tasks.FirstOrDefault(t => t.State == "queued")) != null) {
                lock (processGate) activeTask = item;
                item.CancellationRequested = false;
                item.State = "running"; item.Detail = "正在读取视频信息"; item.Progress = 0; item.Refresh(); Refresh(); SaveHistory();
                try {
                    Directory.CreateDirectory(item.Folder);
                    int exit = await Task.Run(() => Download(item));
                    if (item.CancellationRequested) { item.State = "cancelled"; item.Detail = "已取消。点击重试可继续下载。"; }
                    else if (exit == 0) { item.State = "completed"; item.Progress = 100; item.Detail = "已保存到 " + item.Folder; }
                    else { item.State = "failed"; item.Detail = FailureMessage(item.Log, exit); }
                } catch (Exception error) {
                    item.State = item.CancellationRequested ? "cancelled" : "failed";
                    item.Detail = item.CancellationRequested ? "已取消。点击重试可继续下载。" : error.Message;
                    item.Log = (item.Log ?? "") + Environment.NewLine + error.Message;
                }
                lock (processGate) activeTask = null;
                item.Refresh(); SaveHistory(); Refresh();
            }
        } finally {
            pumping = false;
            if (closingAfterCancel) { allowClose = true; Window.Close(); }
        }
    }

    int Download(DesktopRecord item) {
        string tools = Path.Combine(runtimeRoot, "tools");
        using (var process = new Process()) {
            process.StartInfo = new ProcessStartInfo {
                FileName = Path.Combine(tools, "yt-dlp.exe"), Arguments = Arguments(item, tools), WorkingDirectory = runtimeRoot,
                UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true,
                StandardOutputEncoding = Encoding.UTF8, StandardErrorEncoding = Encoding.UTF8
            };
            process.OutputDataReceived += delegate(object sender, DataReceivedEventArgs e) { if (e.Data != null) DispatchLine(item, e.Data); };
            process.ErrorDataReceived += delegate(object sender, DataReceivedEventArgs e) { if (e.Data != null) DispatchLine(item, e.Data); };
            lock (processGate) {
                if (item.CancellationRequested) return -1;
                process.Start();
                activeProcess = process;
            }
            process.BeginOutputReadLine();
            process.BeginErrorReadLine();
            process.WaitForExit();
            int code = process.ExitCode;
            lock (processGate) activeProcess = null;
            return code;
        }
    }

    void DispatchLine(DesktopRecord item, string line) {
        Window.Dispatcher.BeginInvoke(new Action(delegate { ReadLine(item, line); }));
    }

    void ReadLine(DesktopRecord item, string line) {
        item.Log = (item.Log ?? "") + line + Environment.NewLine;
        if (item.Log.Length > 24000) item.Log = item.Log.Substring(item.Log.Length - 20000);
        if (line.IndexOf("YTD_WATERMARK_NOTICE", StringComparison.OrdinalIgnoreCase) >= 0 || line.Contains("带平台水印")) item.HasWatermark = true;
        if (line.StartsWith("__YTD_TITLE__", StringComparison.Ordinal)) {
            try { item.Title = json.Deserialize<string>(line.Substring(13)); } catch (ArgumentException) { item.Title = line.Substring(13); }
        } else if (line.StartsWith("__YTD_FILE__", StringComparison.Ordinal)) {
            try { item.FilePath = json.Deserialize<string>(line.Substring(12)); } catch (ArgumentException) { item.FilePath = line.Substring(12); }
            item.Title = Path.GetFileNameWithoutExtension(item.FilePath);
        }
        if (item.State == "running") {
            var progress = ProgressPattern.Match(line);
            if (progress.Success) {
                double number;
                if (Double.TryParse(progress.Groups[1].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out number)) item.Progress = Math.Max(0, Math.Min(100, number));
                item.Detail = "正在下载视频";
            }
            var speed = SpeedPattern.Match(line);
            if (speed.Success) item.Detail = speed.Groups[1].Value + (speed.Groups[2].Success ? "  ·  剩余 " + speed.Groups[2].Value : "");
            if (line.Contains("Merging formats")) { item.Detail = "正在合并视频与音频"; item.Progress = 99; }
        }
        item.Refresh();
    }

    internal static string Quote(string value) {
        if (value.Length == 0) return "\"\"";
        if (!value.Any(c => Char.IsWhiteSpace(c) || c == '"')) return value;
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char c in value) {
            if (c == '\\') { slashes++; continue; }
            result.Append('\\', c == '"' ? slashes * 2 + 1 : slashes);
            result.Append(c); slashes = 0;
        }
        result.Append('\\', slashes * 2);
        return result.Append('"').ToString();
    }

    static string Arguments(DesktopRecord item, string tools) {
        string[] arguments = {
            "--ignore-config", "--ffmpeg-location", tools, "--plugin-dirs", Path.Combine(tools, "yt-dlp-plugins"),
            "--no-js-runtimes", "--js-runtimes", "quickjs:" + Path.Combine(tools, "qjs.exe"),
            "--windows-filenames", "--merge-output-format", "mp4", "--concurrent-fragments", "8",
            "--downloader", Path.Combine(tools, "aria2", "aria2c.exe"), "--downloader", "dash,m3u8:native",
            "--downloader-args", "aria2c:-x 8 -s 8 -k 1M --file-allocation=none --summary-interval=1 --console-log-level=warn",
            "-S", Resolutions[Math.Max(0, Math.Min(item.Quality, Resolutions.Length - 1))] + ",vcodec:h264,acodec:aac",
            "--no-playlist", "--newline", "--encoding", "utf-8", "--no-simulate", "--progress", "--no-colors",
            "--print", "before_dl:__YTD_TITLE__%(title)j", "--print", "after_move:__YTD_FILE__%(filepath)j",
            "-o", Path.Combine(item.Folder, "%(title).150B [%(id)s].%(ext)s"), "--", item.Url
        };
        return String.Join(" ", arguments.Select(Quote));
    }

    static string FailureMessage(string log, int code) {
        string message = (log ?? "").Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries).LastOrDefault(l => l.StartsWith("ERROR:", StringComparison.OrdinalIgnoreCase));
        return message == null ? "下载未完成（错误码 " + code + "），可查看日志后重试。" : message.Substring(6).Trim();
    }

    void TaskAction(object sender, RoutedEventArgs e) {
        var button = e.OriginalSource as Button;
        if (button == null) return;
        var item = button.DataContext as DesktopRecord;
        if (item == null) return;
        switch (button.Tag as string) {
            case "cancel": Cancel(item); break;
            case "retry":
                if (!item.CanRetry || closingAfterCancel) return;
                item.State = "queued"; item.Progress = 0; item.Detail = "等待下载"; item.FilePath = ""; item.HasWatermark = false; item.Log = "";
                item.Refresh(); SaveHistory(); Refresh(); Pump(); break;
            case "open": OpenPath(item.FilePath, false); break;
            case "folder": OpenPath(item.FilePath, true); break;
            case "log": ShowLog(item); break;
        }
        e.Handled = true;
    }

    async void Cancel(DesktopRecord item) {
        if (item.State == "queued") {
            item.State = "cancelled"; item.Detail = "已从等待队列中取消"; item.Refresh(); SaveHistory(); Refresh(); return;
        }
        if (item != activeTask || !item.CanCancel) return;
        item.CancellationRequested = true;
        item.State = "cancelling"; item.Detail = "正在停止下载"; item.Refresh(); Refresh();
        try { await Task.Run(() => StopProcessTree(item)); }
        catch (Exception error) {
            if (item == activeTask && item.State == "cancelling") {
                item.CancellationRequested = false;
                item.State = "running"; item.Detail = "下载仍在继续，可再次取消。"; item.Refresh(); Refresh();
            }
            closingAfterCancel = false;
            Notice("未能取消下载：" + error.Message, true);
        }
    }

    void StopProcessTree(DesktopRecord item) {
        lock (processGate) {
            // A delayed cancellation must never kill the next queued download.
            if (activeTask != item) return;
            if (activeProcess == null || activeProcess.HasExited) return;
            using (var killer = Process.Start(new ProcessStartInfo {
                FileName = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.System), "taskkill.exe"),
                Arguments = "/PID " + activeProcess.Id.ToString(CultureInfo.InvariantCulture) + " /T /F",
                UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true
            })) {
                string output = killer.StandardOutput.ReadToEnd();
                string error = killer.StandardError.ReadToEnd();
                killer.WaitForExit();
                if (killer.ExitCode != 0 && !activeProcess.HasExited) throw new IOException(String.IsNullOrWhiteSpace(error) ? output : error);
            }
        }
    }

    void OnClosing(object sender, CancelEventArgs e) {
        if (allowClose || !pumping) { SaveSettings(); SaveHistory(); return; }
        e.Cancel = true;
        if (closingAfterCancel) return;
        if (MessageBox.Show(Window, "还有未完成的下载。关闭将取消当前下载和等待中的任务，之后可在“未完成”中重试。", "关闭下载器？", MessageBoxButton.OKCancel, MessageBoxImage.Question) != MessageBoxResult.OK) return;
        closingAfterCancel = true;
        foreach (var pending in tasks.Where(t => t.State == "queued").ToList()) Cancel(pending);
        if (activeTask != null) Cancel(activeTask);
    }

    void OpenPath(string path, bool select) {
        try {
            if (String.IsNullOrWhiteSpace(path) || (!File.Exists(path) && !Directory.Exists(path))) { Notice("文件或目录已被移动、重命名或删除。", true); return; }
            if (select) Process.Start(new ProcessStartInfo("explorer.exe", "/select," + Quote(path)) { UseShellExecute = true });
            else Process.Start(new ProcessStartInfo(path) { UseShellExecute = true });
        } catch (Exception error) { Notice("无法打开：" + error.Message, true); }
    }

    void ShowLog(DesktopRecord item) {
        var logWindow = new Window {
            Title = "下载日志", Owner = Window, Width = 760, Height = 520, MinWidth = 520, MinHeight = 320,
            WindowStartupLocation = WindowStartupLocation.CenterOwner, Background = Brush("#F4F7F7"), FontFamily = new FontFamily("Microsoft YaHei UI")
        };
        var panel = new DockPanel { Margin = new Thickness(22) };
        var title = new TextBlock { Text = item.Title, FontSize = 17, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0,0,0,14), TextTrimming = TextTrimming.CharacterEllipsis };
        DockPanel.SetDock(title, Dock.Top); panel.Children.Add(title);
        var copy = new Button { Content = "复制日志", HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0,12,0,0), Padding = new Thickness(16,8,16,8) };
        copy.Click += delegate { try { Clipboard.SetText(item.Log ?? "暂无日志"); } catch (System.Runtime.InteropServices.ExternalException) { copy.Content = "剪贴板忙，请重试"; } };
        DockPanel.SetDock(copy, Dock.Bottom); panel.Children.Add(copy);
        var text = new TextBox { Text = String.IsNullOrEmpty(item.Log) ? "暂无日志，任务尚未开始。" : item.Log, IsReadOnly = true, TextWrapping = TextWrapping.Wrap, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Padding = new Thickness(12), Background = Brushes.White, FontFamily = new FontFamily("Consolas, Microsoft YaHei UI"), FontSize = 12, BorderThickness = new Thickness(1), BorderBrush = Brush("#DFE7E6") };
        panel.Children.Add(text); logWindow.Content = panel; logWindow.ShowDialog();
    }
}
