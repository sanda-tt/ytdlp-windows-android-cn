using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

// A single distribution file. Runtime files are expanded once into the user's cache.
static class QuickPortable {
    static readonly string Home = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SandaVideoDownloader");
    static readonly string Runtime = Path.Combine(Home, "runtime", "1.1.1-quick1");

    static void Prepare() {
        string marker = Path.Combine(Runtime, ".ready");
        if (File.Exists(marker)) return;
        using (var splash = new Form { Text = "视频下载器", Width = 360, Height = 125,
            StartPosition = FormStartPosition.CenterScreen, FormBorderStyle = FormBorderStyle.FixedDialog,
            ControlBox = false }) {
            splash.Controls.Add(new Label { Text = "首次启动，正在准备运行组件…", AutoSize = true, Left = 25, Top = 20 });
            splash.Controls.Add(new ProgressBar { Left = 25, Top = 50, Width = 295, Style = ProgressBarStyle.Marquee });
            splash.Show();
            Application.DoEvents();
            Directory.CreateDirectory(Runtime);
            using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
            using (var zip = new ZipArchive(stream, ZipArchiveMode.Read)) {
                foreach (var entry in zip.Entries) {
                    string destination = Path.Combine(Runtime, entry.FullName.Replace('/', Path.DirectorySeparatorChar));
                    Directory.CreateDirectory(Path.GetDirectoryName(destination));
                    using (var input = entry.Open())
                    using (var output = File.Create(destination)) input.CopyTo(output);
                    Application.DoEvents();
                }
            }
            File.WriteAllText(marker, "1.1.1-quick1");
        }
    }

    static string Configure() {
        string data = Path.Combine(Home, "settings");
        string config = Path.Combine(data, "yt-dlg", "settings.json");
        string tools = Path.Combine(Runtime, "tools").Replace('\\', '/');
        var json = new JavaScriptSerializer();
        Dictionary<string, object> settings;
        if (File.Exists(config)) {
            settings = json.Deserialize<Dictionary<string, object>>(File.ReadAllText(config));
        } else {
            string downloads = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "视频下载器");
            Directory.CreateDirectory(downloads);
            settings = new Dictionary<string, object> {
                { "save_path", downloads }, { "save_path_dirs", new string[] { downloads } },
                { "locale_name", "zh_CN" }, { "selected_format", "0" }, { "video_format", "0" },
                { "output_template", "%(title)s [%(id)s].%(ext)s" }, { "workers_number", 1 },
                { "ignore_errors", false }, { "retries", 5 }, { "native_hls", true }, { "ignore_config", true }
            };
            settings["cmd_args"] = "--ffmpeg-location \"" + tools + "\" --plugin-dirs \"" + tools + "/yt-dlp-plugins\""
                + " --no-js-runtimes --js-runtimes \"quickjs:" + tools + "/qjs.exe\""
                + " --windows-filenames --merge-output-format mp4 --concurrent-fragments 8"
                + " --downloader \"" + tools + "/aria2/aria2c.exe\" --downloader \"dash,m3u8:native\""
                + " --downloader-args \"aria2c:-x 8 -s 8 -k 1M --file-allocation=none --summary-interval=1 --console-log-level=warn\""
                + " -S \"res,vcodec:h264,acodec:aac\"";
        }
        // yt-dlg replaces rather than merges settings; it needs every default key.
        using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("defaults.json"))
        using (var reader = new StreamReader(stream, Encoding.UTF8)) {
            var defaults = json.Deserialize<Dictionary<string, object>>(reader.ReadToEnd());
            foreach (var pair in defaults) {
                if (!settings.ContainsKey(pair.Key)) settings[pair.Key] = pair.Value;
            }
        }
        settings["youtubedl_path"] = Path.Combine(Runtime, "tools");
        settings["cli_backend"] = "yt-dlp.exe";
        Directory.CreateDirectory(Path.GetDirectoryName(config));
        File.WriteAllText(config, json.Serialize(settings), new UTF8Encoding(false));
        return data;
    }

    [STAThread]
    static int Main(string[] args) {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        try {
            using (var gate = new Mutex(false, "Local\\SandaVideoDownloaderQuickPrepare")) {
                bool acquired;
                try { acquired = gate.WaitOne(30000); }
                catch (AbandonedMutexException) { acquired = true; }
                if (!acquired) throw new IOException("另一个下载器正在准备运行组件，请稍后重试。");
                try {
                    Prepare();
                    string data = Configure();
                    if (args.Length == 1 && args[0] == "--prepare-only") return 0;
                    var start = new ProcessStartInfo(Path.Combine(Runtime, "yt-dlg.exe")) {
                        WorkingDirectory = Runtime, UseShellExecute = false
                    };
                    start.EnvironmentVariables["APPDATA"] = data;
                    start.EnvironmentVariables["LOCALAPPDATA"] = data;
                    Process.Start(start);
                } finally { gate.ReleaseMutex(); }
            }
            return 0;
        } catch (Exception error) {
            MessageBox.Show(error.Message, "视频下载器启动失败", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
