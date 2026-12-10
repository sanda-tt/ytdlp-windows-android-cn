using System;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

// A single distribution file. Runtime files are expanded once into the user's cache.
static class QuickPortable {
    static readonly string Home = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SandaVideoDownloader");
    static readonly string Runtime = Path.Combine(Home, "runtime", "1.2.0-desktop1");

    static void Prepare() {
        string marker = Path.Combine(Runtime, ".ready");
        if (File.Exists(marker)) return;
        using (var splash = new Form { Text = "视频下载器", Width = 420, Height = 155,
            StartPosition = FormStartPosition.CenterScreen, FormBorderStyle = FormBorderStyle.FixedDialog,
            BackColor = System.Drawing.Color.FromArgb(244, 247, 247),
            Font = new System.Drawing.Font("Microsoft YaHei UI", 10), ControlBox = false }) {
            splash.Controls.Add(new Label { Text = "首次启动，正在准备下载器…", AutoSize = true, Left = 28, Top = 25 });
            splash.Controls.Add(new ProgressBar { Left = 28, Top = 65, Width = 345, Height = 6, Style = ProgressBarStyle.Marquee });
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
            File.WriteAllText(marker, "1.2.0-desktop1");
        }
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
                    if (args.Length == 1 && args[0] == "--prepare-only") return 0;
                } finally { gate.ReleaseMutex(); }
            }
            DesktopApp.Run(Runtime, Path.Combine(Home, "settings"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "视频下载器"));
            return 0;
        } catch (Exception error) {
            MessageBox.Show(error.Message, "视频下载器启动失败", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
