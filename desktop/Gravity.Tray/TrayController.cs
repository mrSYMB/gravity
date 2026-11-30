using System;
using System.Threading;
using System.Threading.Tasks;

namespace Gravity.Tray
{
    internal static class TrayTimeouts
    {
        public const int ProbeRequest = 2000;
        public const int ServiceProcess = 35000;
        public const int KillWait = 2000;
        public const int OutputDrain = 2000;
        public const int Attempts = 8;
        public const int ConfirmationDelay = 400;
        public const int MaximumOperation = 2 * ProbeRequest + ServiceProcess + KillWait + OutputDrain + Attempts * (2 * ProbeRequest + ConfirmationDelay);
        public const int PipeServer = 90000;
        public const int PipeClient = 95000;

        public static async Task<bool> CompletesAsync(Task operation, int milliseconds)
        {
            return await Task.WhenAny(operation, Task.Delay(milliseconds)) == operation;
        }
    }
    public enum GatewayState { Unknown, Stopped, Running, NoUpstream, Unauthorized }

    public interface IGatewayControl
    {
        Task<GatewayState> ProbeAsync();
        Task<bool> RunAsync(string operation);
    }

    public sealed class ActionResult
    {
        public bool Success;
        public bool Exit;
        public string Error = "";
    }

    // Only these actions can reach the installed CLI. Exit is successful only
    // after the gateway has actually stopped; a failed stop keeps the tray alive.
    public sealed class TrayController
    {
        private readonly IGatewayControl gateway;
        private readonly SemaphoreSlim gate = new SemaphoreSlim(1, 1);
        private readonly SemaphoreSlim polling = new SemaphoreSlim(1, 1);
        private readonly object sync = new object();
        private GatewayState state = GatewayState.Unknown;
        private bool busy;
        private string lastError = "";
        private int epoch;
        public event Action Changed;

        public TrayController(IGatewayControl gateway) { this.gateway = gateway; }
        public GatewayState State { get { lock (sync) return state; } }
        public bool Busy { get { lock (sync) return busy; } }
        public string LastError { get { lock (sync) return lastError; } }
        private void Notify() { var handler = Changed; if (handler != null) handler(); }

        public async Task RefreshAsync()
        {
            if (!await polling.WaitAsync(0)) return;
            try
            {
                int started;
                lock (sync) { if (busy) return; started = epoch; }
                GatewayState next;
                try { next = await gateway.ProbeAsync(); } catch { next = GatewayState.Unknown; }
                lock (sync) { if (busy || epoch != started) return; state = next; }
                Notify();
            }
            finally { polling.Release(); }
        }

        public async Task<ActionResult> ExecuteAsync(string action)
        {
            if (action != "start" && action != "stop" && action != "restart" && action != "exit")
                return new ActionResult { Error = "Неизвестная команда." };
            if (!await gate.WaitAsync(0)) return new ActionResult { Error = "Дождитесь завершения текущей операции." };
            try
            {
                lock (sync) { busy = true; epoch++; lastError = ""; }
                Notify();
                if (action == "exit")
                {
                    try
                    {
                        if (await gateway.ProbeAsync() == GatewayState.Stopped)
                        {
                            lock (sync) state = GatewayState.Stopped;
                            return new ActionResult { Success = true, Exit = true };
                        }
                    }
                    catch { }
                }
                bool succeeded;
                try { succeeded = await gateway.RunAsync(action == "exit" ? "stop" : action); }
                catch { succeeded = false; }
                if (succeeded)
                {
                    for (int attempt = 0; attempt < TrayTimeouts.Attempts; attempt++)
                    {
                        GatewayState next;
                        try { next = await gateway.ProbeAsync(); } catch { next = GatewayState.Unknown; }
                        lock (sync) state = next;
                        bool expected = action == "stop" || action == "exit"
                            ? next == GatewayState.Stopped
                            : next == GatewayState.Running || next == GatewayState.NoUpstream || next == GatewayState.Unauthorized;
                        if (expected) return new ActionResult { Success = true, Exit = action == "exit" };
                        await Task.Delay(TrayTimeouts.ConfirmationDelay);
                    }
                }
                lock (sync) lastError = "Не удалось подтвердить действие. Проверьте журнал и попробуйте ещё раз.";
                return new ActionResult { Error = LastError };
            }
            finally
            {
                lock (sync) { busy = false; epoch++; }
                gate.Release();
                Notify();
            }
        }

        public static string Caption(GatewayState state)
        {
            switch (state)
            {
                case GatewayState.Stopped: return "Шлюз остановлен";
                case GatewayState.Running: return "Шлюз работает";
                case GatewayState.NoUpstream: return "Antigravity не подключён";
                case GatewayState.Unauthorized: return "Проверьте токен шлюза";
                default: return "Статус недоступен";
            }
        }
    }
}
