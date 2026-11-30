using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Pipes;
using System.Reflection;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Security.AccessControl;
using System.Security.Principal;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

[assembly: AssemblyTitle("Gravity")]
[assembly: AssemblyProduct("Gravity Tray")]
[assembly: AssemblyVersion("1.1.0.0")]
[assembly: AssemblyFileVersion("1.1.0.0")]

namespace Gravity.Tray
{
    [DataContract] public sealed class TrayReply
    {
        [DataMember(Name = "ok")] public bool Ok;
        [DataMember(Name = "version")] public string Version = "1.1.0";
        [DataMember(Name = "pid")] public int Pid = Process.GetCurrentProcess().Id;
        [DataMember(Name = "executable")] public string Executable = Application.ExecutablePath;
        [DataMember(Name = "iconVisible")] public bool IconVisible;
        [DataMember(Name = "status")] public string Status = "Unknown";
        [DataMember(Name = "busy")] public bool Busy;
        [DataMember(Name = "error")] public string Error = "";
    }

    internal static class Program
    {
        internal static string PipeName { get { return "Gravity.Tray." + WindowsIdentity.GetCurrent().User.Value + "." + Process.GetCurrentProcess().SessionId; } }
        [STAThread] public static int Main(string[] args)
        {
            if (args.Length == 1)
            {
                string command = args[0].TrimStart('-');
                if (command != "status" && command != "quit" && command != "start" && command != "stop" && command != "restart" && command != "exit") return 2;
                try
                {
                    string reply = RequestAsync(command).GetAwaiter().GetResult();
                    PrintReply(reply);
                    using (var stream = new MemoryStream(Encoding.UTF8.GetBytes(reply)))
                        return ((TrayReply)new DataContractJsonSerializer(typeof(TrayReply)).ReadObject(stream)).Ok ? 0 : 1;
                }
                catch { PrintReply("{\"ok\":false,\"error\":\"Gravity tray is not available\"}"); return 1; }
            }
            if (args.Length != 0) return 2;
            var security = new MutexSecurity();
            security.SetAccessRuleProtection(true, false);
            security.AddAccessRule(new MutexAccessRule(WindowsIdentity.GetCurrent().User, MutexRights.FullControl, AccessControlType.Allow));
            bool created;
            using (var singleton = new Mutex(true, "Local\\" + PipeName, out created, security))
            {
                if (!created) return 0;
                try
                {
                    Application.EnableVisualStyles();
                    Application.SetCompatibleTextRenderingDefault(false);
                    using (var context = new TrayContext()) Application.Run(context);
                    return 0;
                }
                catch { return 1; }
                finally { singleton.ReleaseMutex(); }
            }
        }

        private static void PrintReply(string json)
        {
            // GUI-subsystem processes have no console code page. Write UTF-8
            // directly to the inherited redirected handle instead of Console.Out.
            using (var output = new StreamWriter(Console.OpenStandardOutput(), new UTF8Encoding(false)))
                output.WriteLine(json);
        }

        private static async Task<string> RequestAsync(string command)
        {
            using (var client = new NamedPipeClientStream(".", PipeName, PipeDirection.InOut, PipeOptions.Asynchronous))
            {
                await client.ConnectAsync(1500);
                var writer = new StreamWriter(client, new UTF8Encoding(false), 1024, true) { AutoFlush = true };
                var reader = new StreamReader(client, Encoding.UTF8, false, 1024, true);
                await writer.WriteLineAsync(command);
                Task<string> reply = reader.ReadLineAsync();
                if (await Task.WhenAny(reply, Task.Delay(TrayTimeouts.PipeClient)) != reply) throw new TimeoutException();
                string result = await reply;
                if (result == null) throw new IOException("Tray closed without a reply");
                await writer.WriteLineAsync("ack");
                return result;
            }
        }
    }

    internal sealed class TrayContext : ApplicationContext
    {
        private readonly Control dispatcher = new Control();
        private readonly NotifyIcon icon;
        private readonly ContextMenuStrip menu = new ContextMenuStrip();
        private readonly ToolStripMenuItem status = new ToolStripMenuItem { Enabled = false };
        private readonly ToolStripMenuItem pair = new ToolStripMenuItem("Подключить телефон…");
        private PairingForm pairingForm;
        private readonly ToolStripMenuItem start = new ToolStripMenuItem("Запустить шлюз");
        private readonly ToolStripMenuItem restart = new ToolStripMenuItem("Перезапустить шлюз");
        private readonly ToolStripMenuItem stop = new ToolStripMenuItem("Остановить шлюз");
        private readonly ToolStripMenuItem exit = new ToolStripMenuItem("Выйти из Gravity");
        private readonly System.Windows.Forms.Timer timer = new System.Windows.Forms.Timer { Interval = 4000 };
        private readonly CancellationTokenSource lifetime = new CancellationTokenSource();
        private readonly string data;
        private readonly GatewayControl gateway;
        private readonly TrayController controller;
        private Task listener;
        private bool disposed;

        public TrayContext()
        {
            data = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".gravity");
            gateway = new GatewayControl(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "gravity.exe"), data);
            controller = new TrayController(gateway);
            dispatcher.CreateControl();
            // Force a message handle before the pipe thread can marshal callbacks.
            IntPtr handle = dispatcher.Handle;
            using (var resource = Assembly.GetExecutingAssembly().GetManifestResourceStream("Gravity.ico"))
                icon = new NotifyIcon { Icon = new Icon(resource, new Size(32, 32)), Text = "Gravity", ContextMenuStrip = menu };
            menu.Items.AddRange(new ToolStripItem[] { status, new ToolStripSeparator(), pair, new ToolStripSeparator(), start, restart, stop,
                new ToolStripSeparator(), new ToolStripMenuItem("Открыть папку Gravity", null, delegate { OpenFile(data, true); }),
                new ToolStripMenuItem("Открыть журнал", null, delegate { OpenFile(Path.Combine(data, "logs", "service.log"), false); }),
                new ToolStripSeparator(), exit });
            exit.ToolTipText = "Остановить шлюз и убрать значок. Автозапуск при следующем входе в Windows сохранится.";
            pair.Click += delegate {
                if (pairingForm == null || pairingForm.IsDisposed) pairingForm = new PairingForm(gateway, icon.Icon);
                pairingForm.Show(); pairingForm.Activate();
            };
            start.Click += async delegate { await PerformAsync("start", true); };
            restart.Click += async delegate { await PerformAsync("restart", true); };
            stop.Click += async delegate { await PerformAsync("stop", true); };
            exit.Click += async delegate { await PerformAsync("exit", true); };
            menu.Opening += delegate { UpdatePresentation(); };
            controller.Changed += delegate { Dispatch(UpdatePresentation); };
            timer.Tick += async delegate { await controller.RefreshAsync(); };
            UpdatePresentation();
            icon.Visible = true;
            listener = ListenAsync(lifetime.Token);
            timer.Start();
        }

        private void Dispatch(Action action)
        {
            if (disposed) return;
            try { dispatcher.BeginInvoke(action); } catch (InvalidOperationException) { }
        }

        private void UpdatePresentation()
        {
            if (disposed) return;
            status.Text = "Gravity — " + (controller.Busy ? "выполняется операция…" : TrayController.Caption(controller.State));
            icon.Text = ("Gravity: " + TrayController.Caption(controller.State));
            start.Enabled = !controller.Busy && controller.State != GatewayState.Running && controller.State != GatewayState.NoUpstream && controller.State != GatewayState.Unauthorized;
            stop.Enabled = restart.Enabled = !controller.Busy && controller.State != GatewayState.Stopped;
            pair.Enabled = !controller.Busy && controller.State != GatewayState.Stopped;
            exit.Enabled = !controller.Busy;
        }

        private async Task<ActionResult> PerformAsync(string action, bool interactive)
        {
            var result = await controller.ExecuteAsync(action);
            if (!result.Success && interactive)
                MessageBox.Show(result.Error, "Gravity", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            if (result.Exit && interactive) ExitThread();
            return result;
        }

        private void OpenFile(string path, bool folder)
        {
            try
            {
                if (folder && Directory.Exists(path)) Process.Start("explorer.exe", "\"" + path + "\"");
                else if (!folder && File.Exists(path)) Process.Start("notepad.exe", "\"" + path + "\"");
                else MessageBox.Show("Файл ещё не создан.", "Gravity", MessageBoxButtons.OK, MessageBoxIcon.Information);
            }
            catch { MessageBox.Show("Не удалось открыть файл.", "Gravity", MessageBoxButtons.OK, MessageBoxIcon.Warning); }
        }

        private TrayReply Snapshot(bool ok, string error)
        {
            return new TrayReply { Ok = ok, IconVisible = !disposed && icon.Visible,
                Status = controller.State.ToString(), Busy = controller.Busy, Error = error ?? "" };
        }

        private async Task ListenAsync(CancellationToken cancel)
        {
            while (!cancel.IsCancellationRequested)
            {
                var security = new PipeSecurity();
                security.SetAccessRuleProtection(true, false);
                security.AddAccessRule(new PipeAccessRule(WindowsIdentity.GetCurrent().User, PipeAccessRights.FullControl, AccessControlType.Allow));
                using (var pipe = new NamedPipeServerStream(Program.PipeName, PipeDirection.InOut, 1,
                    PipeTransmissionMode.Byte, PipeOptions.Asynchronous, 1024, 1024, security))
                {
                    try
                    {
                        await pipe.WaitForConnectionAsync(cancel).ConfigureAwait(false);
                        var reader = new StreamReader(pipe, Encoding.UTF8, false, 1024, true);
                        var writer = new StreamWriter(pipe, new UTF8Encoding(false), 1024, true) { AutoFlush = true };
                        Task<string> read = reader.ReadLineAsync();
                        if (await Task.WhenAny(read, Task.Delay(2000, cancel)).ConfigureAwait(false) != read) continue;
                        string command = await read.ConfigureAwait(false);
                        if (command == null || command.Length > 16) continue;
                        var completed = new TaskCompletionSource<TrayReply>();
                        bool quit = false;
                        Dispatch(async delegate {
                            if (command == "status") completed.TrySetResult(Snapshot(true, ""));
                            else if (command == "quit") {
                                quit = !controller.Busy;
                                completed.TrySetResult(Snapshot(quit, quit ? "" : "Дождитесь завершения операции."));
                            }
                            else {
                                var result = await PerformAsync(command, false);
                                quit = result.Exit;
                                completed.TrySetResult(Snapshot(result.Success, result.Error));
                            }
                        });
                        Task finished = await Task.WhenAny(completed.Task, Task.Delay(TrayTimeouts.PipeServer, cancel)).ConfigureAwait(false);
                        if (finished != completed.Task) continue;
                        string json;
                        using (var buffer = new MemoryStream()) {
                            new DataContractJsonSerializer(typeof(TrayReply)).WriteObject(buffer, await completed.Task.ConfigureAwait(false));
                            json = Encoding.UTF8.GetString(buffer.ToArray());
                        }
                        await writer.WriteLineAsync(json).ConfigureAwait(false);
                        // Windows named-pipe close may discard unread buffered
                        // data. The client acknowledges receipt before exit/dispose.
                        var ack = reader.ReadLineAsync();
                        await Task.WhenAny(ack, Task.Delay(2000, cancel)).ConfigureAwait(false);
                        if (quit) { Dispatch(ExitThread); return; }
                    }
                    catch (OperationCanceledException) { return; }
                    catch (IOException) { }
                    catch (ObjectDisposedException) { return; }
                }
            }
        }

        protected override void ExitThreadCore()
        {
            if (!disposed) { disposed = true; timer.Stop(); lifetime.Cancel(); icon.Visible = false; }
            base.ExitThreadCore();
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing) {
                if (!disposed) { disposed = true; lifetime.Cancel(); }
                if (pairingForm != null) pairingForm.Dispose();
                timer.Dispose(); icon.Visible = false; icon.Icon.Dispose(); icon.Dispose(); menu.Dispose();
                dispatcher.Dispose(); gateway.Dispose();
            }
            base.Dispose(disposing);
        }
    }
}
