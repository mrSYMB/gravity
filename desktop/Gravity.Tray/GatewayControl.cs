using System;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Threading.Tasks;
using System.Threading;

namespace Gravity.Tray
{
    public sealed class GatewayControl : IGatewayControl, IDisposable
    {
        private readonly string binary;
        private readonly string data;
        private readonly HttpClient http;
        private readonly Func<bool?> processRunning;

        public GatewayControl(string binary, string data) : this(binary, data, null) { }
        internal GatewayControl(string binary, string data, Func<bool?> processRunning, HttpMessageHandler transport = null)
        {
            this.binary = binary;
            this.data = data;
            this.processRunning = processRunning ?? IsOwnedProcessRunning;
            http = new HttpClient(transport ?? new HttpClientHandler { UseProxy = false, AllowAutoRedirect = false });
            http.Timeout = TimeSpan.FromMilliseconds(TrayTimeouts.ProbeRequest);
            http.MaxResponseContentBufferSize = 65536;
        }

        public async Task<GatewayState> ProbeAsync()
        {
            // A refused/filtered loopback connection can look like a timeout in
            // Framework HttpClient. An absent exact executable is definitive;
            // a network timeout while it exists remains Unknown, never Stopped.
            if (await Task.Run(processRunning) == false) return GatewayState.Stopped;
            try
            {
                using (var response = await http.GetAsync("http://127.0.0.1:58900/healthz"))
                {
                    if (!response.IsSuccessStatusCode) return GatewayState.Unknown;
                }
            }
            catch (HttpRequestException) { return GatewayState.Unknown; }
            catch { return GatewayState.Unknown; }
            try
            {
                string token = File.ReadAllText(Path.Combine(data, "admin_token")).Trim();
                using (var request = new HttpRequestMessage(HttpMethod.Get, "http://127.0.0.1:58900/gateway/status"))
                {
                    request.Headers.Authorization = new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", token);
                    request.Headers.Add("X-Forwarded-For", "127.0.0.1");
                    using (var response = await http.SendAsync(request))
                    {
                        if (response.StatusCode == HttpStatusCode.Unauthorized) return GatewayState.Unauthorized;
                        if (!response.IsSuccessStatusCode) return GatewayState.Unknown;
                        using (var stream = await response.Content.ReadAsStreamAsync())
                        {
                            var status = (GatewayStatus)new DataContractJsonSerializer(typeof(GatewayStatus)).ReadObject(stream);
                            return status.Status == "connected" && status.Upstream != null && status.Upstream.Healthy
                                ? GatewayState.Running : GatewayState.NoUpstream;
                        }
                    }
                }
            }
            catch (IOException) { return GatewayState.Unauthorized; }
            catch (UnauthorizedAccessException) { return GatewayState.Unauthorized; }
            catch { return GatewayState.Unknown; }
        }

        public async Task<PairingInvitation> CreateInvitationAsync(CancellationToken cancel)
        {
            string token = File.ReadAllText(Path.Combine(data, "admin_token")).Trim();
            using (var request = new HttpRequestMessage(HttpMethod.Post, "http://127.0.0.1:58900/api/v1/auth/gravity/session"))
            {
                request.Headers.Authorization = new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", token);
                using (var response = await http.SendAsync(request, cancel))
                {
                    if (response.StatusCode == HttpStatusCode.ServiceUnavailable)
                        throw new InvalidOperationException("Включите Tailscale на компьютере и повторите попытку.");
                    if (response.StatusCode == HttpStatusCode.NotFound)
                        throw new InvalidOperationException("Для QR-подключения обновите шлюз Gravity.");
                    if (!response.IsSuccessStatusCode)
                        throw new InvalidOperationException("Не удалось создать приглашение. Проверьте, что шлюз запущен. При частых попытках подождите минуту.");
                    using (var stream = await response.Content.ReadAsStreamAsync())
                        return (PairingInvitation)new DataContractJsonSerializer(typeof(PairingInvitation)).ReadObject(stream);
                }
            }
        }

        public async Task<bool> RunAsync(string operation)
        {
            if (operation != "start" && operation != "stop" && operation != "restart") return false;
            if (!File.Exists(binary)) return false;
            var info = new ProcessStartInfo(binary, "service " + operation) {
                UseShellExecute = false, CreateNoWindow = true, WindowStyle = ProcessWindowStyle.Hidden,
                RedirectStandardOutput = true, RedirectStandardError = true, WorkingDirectory = data
            };
            info.EnvironmentVariables["GRAVITY_DATA_DIR"] = data;
            using (var process = new Process { StartInfo = info })
            {
                process.Start();
                // Drain both streams concurrently, but never log credentials or CLI text.
                Task<string> stdout = process.StandardOutput.ReadToEndAsync();
                Task<string> stderr = process.StandardError.ReadToEndAsync();
                bool exited = await Task.Run(() => process.WaitForExit(TrayTimeouts.ServiceProcess));
                if (!exited)
                {
                    try { process.Kill(); process.WaitForExit(TrayTimeouts.KillWait); } catch { }
                    return false;
                }
                var drained = Task.WhenAll(stdout, stderr);
                if (!await TrayTimeouts.CompletesAsync(drained, TrayTimeouts.OutputDrain))
                {
                    // A descendant holding an inherited output pipe must not keep
                    // the controller busy forever. Dispose closes our readers.
                    ObserveFailure(drained);
                    return false;
                }
                await drained;
                return process.ExitCode == 0;
            }
        }

        public void Dispose() { http.Dispose(); }
        private bool? IsOwnedProcessRunning()
        {
            bool uncertain = false;
            foreach (var process in Process.GetProcessesByName("gravity"))
            {
                using (process)
                {
                    try
                    {
                        if (!process.HasExited && process.MainModule != null &&
                            String.Equals(Path.GetFullPath(process.MainModule.FileName), Path.GetFullPath(binary), StringComparison.OrdinalIgnoreCase)) return true;
                    }
                    catch (System.ComponentModel.Win32Exception) { uncertain = true; }
                    catch (InvalidOperationException) { }
                }
            }
            return uncertain ? (bool?)null : false;
        }
        private static void ObserveFailure(Task operation)
        {
            operation.ContinueWith(task => { var observed = task.Exception; },
                TaskContinuationOptions.OnlyOnFaulted | TaskContinuationOptions.ExecuteSynchronously);
        }
        [DataContract] private sealed class GatewayStatus
        {
            [DataMember(Name = "status")] public string Status { get; set; }
            [DataMember(Name = "upstream")] public UpstreamStatus Upstream { get; set; }
        }
        [DataContract] private sealed class UpstreamStatus
        {
            [DataMember(Name = "is_healthy")] public bool Healthy { get; set; }
        }
    }

    [DataContract] public sealed class PairingInvitation
    {
        [DataMember(Name = "uri")] public string URI { get; set; }
        [DataMember(Name = "png_base64")] public string PNG { get; set; }
        [DataMember(Name = "expires_at")] public string ExpiresAt { get; set; }
        [DataMember(Name = "origin")] public string Origin { get; set; }
    }
}
