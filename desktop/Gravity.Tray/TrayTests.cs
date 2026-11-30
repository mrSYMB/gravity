using System;
using System.Collections.Generic;
using System.Drawing;
using System.Reflection;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;

namespace Gravity.Tray
{
    internal sealed class RefusedHttp : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var result = new TaskCompletionSource<HttpResponseMessage>();
            result.SetException(new HttpRequestException("inert refusal fixture"));
            return result.Task;
        }
    }
    internal sealed class FakeGateway : IGatewayControl
    {
        public GatewayState State = GatewayState.Stopped;
        public bool Succeeds = true;
        public bool ProbeThrows;
        public TaskCompletionSource<bool> Pending;
        public TaskCompletionSource<GatewayState> PendingProbe;
        public List<string> Commands = new List<string>();
        public Task<GatewayState> ProbeAsync()
        {
            if (ProbeThrows) throw new InvalidOperationException();
            if (PendingProbe != null) return PendingProbe.Task;
            return Task.FromResult(State);
        }
        public async Task<bool> RunAsync(string operation)
        {
            Commands.Add(operation);
            if (Pending != null) await Pending.Task;
            if (Succeeds) State = operation == "stop" ? GatewayState.Stopped : GatewayState.Running;
            return Succeeds;
        }
    }

    internal static class TrayTests
    {
        private static int checks;
        private static void Assert(bool condition, string message)
        {
            if (!condition) throw new Exception(message);
            checks++;
        }
        public static int Main()
        {
            try { VerifyAsync().GetAwaiter().GetResult(); Console.WriteLine("Gravity tray: " + checks + " assertions passed; no UI or network listeners created."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error.Message); return 1; }
        }
        private static async Task VerifyAsync()
        {
            using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("Gravity.ico"))
            using (var icon = new Icon(stream, new Size(16, 16)))
                Assert(icon.Handle != IntPtr.Zero, "Approved icon resource must load at tray size");
            var fake = new FakeGateway();
            var controller = new TrayController(fake);
            Assert(!(await controller.ExecuteAsync("arbitrary --argument")).Success && fake.Commands.Count == 0, "Unknown commands must never execute a process");
            Assert((await controller.ExecuteAsync("start")).Success && controller.State == GatewayState.Running, "Start must confirm a running gateway");
            Assert((await controller.ExecuteAsync("restart")).Success && fake.Commands[1] == "restart", "Restart must use the existing service command");
            var exit = await controller.ExecuteAsync("exit");
            Assert(exit.Success && exit.Exit && fake.Commands[2] == "stop", "Exit must stop the gateway before closing its icon");
            int stoppedCount = fake.Commands.Count;
            Assert((await controller.ExecuteAsync("exit")).Exit && fake.Commands.Count == stoppedCount, "An already stopped or uninstalled gateway must not prevent closing its tray");
            fake.State = GatewayState.Running; fake.Succeeds = false;
            exit = await controller.ExecuteAsync("exit");
            Assert(!exit.Success && !exit.Exit && controller.LastError.Length > 0, "Failed stop must leave the tray available for recovery");
            fake.Succeeds = true; fake.Pending = new TaskCompletionSource<bool>();
            Task<ActionResult> pending = controller.ExecuteAsync("stop");
            Assert(controller.Busy, "Busy state must be visible while a command runs");
            int before = fake.Commands.Count;
            Assert(!(await controller.ExecuteAsync("restart")).Success && fake.Commands.Count == before, "Concurrent clicks must not launch duplicate operations");
            fake.Pending.SetResult(true);
            Assert((await pending).Success && !controller.Busy, "A completed operation must restore menu availability");
            fake.ProbeThrows = true;
            await controller.RefreshAsync();
            Assert(controller.State == GatewayState.Unknown, "An unknown health result must not be presented as stopped");
            Assert(TrayController.Caption(GatewayState.NoUpstream).Contains("Antigravity"), "Host connection loss needs a distinct status");
            var pollGateway = new FakeGateway { State = GatewayState.Running, PendingProbe = new TaskCompletionSource<GatewayState>() };
            var pollController = new TrayController(pollGateway);
            Task oldPoll = pollController.RefreshAsync();
            var pendingProbe = pollGateway.PendingProbe;
            pollGateway.PendingProbe = null;
            Assert((await pollController.ExecuteAsync("stop")).Success, "A slow background health check must not block Stop");
            pendingProbe.SetResult(GatewayState.Running);
            await oldPoll;
            Assert(pollController.State == GatewayState.Stopped, "A stale health result must not undo a confirmed Stop");
            var heldOutput = new TaskCompletionSource<bool>();
            Assert(!await TrayTimeouts.CompletesAsync(heldOutput.Task, 15), "Inherited output handles must have a bounded drain wait");
            heldOutput.SetResult(true);
            Assert(await TrayTimeouts.CompletesAsync(heldOutput.Task, 15), "Completed output must drain without another delay");
            Assert(TrayTimeouts.MaximumOperation < TrayTimeouts.PipeServer && TrayTimeouts.PipeServer < TrayTimeouts.PipeClient, "IPC budgets must exceed the full bounded CLI and confirmation operation");
            using (var absent = new GatewayControl("inert-test-only", "inert-data", () => false))
                Assert(await absent.ProbeAsync() == GatewayState.Stopped, "An absent installed process must be stopped without any network request");
            using (var present = new GatewayControl("inert-test-only", "inert-data", () => true, new RefusedHttp()))
                Assert(await present.ProbeAsync() == GatewayState.Unknown, "A live process with refused health must never be reported as safely stopped");
        }
    }
}
