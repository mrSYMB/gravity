using System;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace Gravity.Tray
{
    internal sealed class PairingForm : Form
    {
        private readonly GatewayControl gateway;
        private readonly CancellationTokenSource lifetime = new CancellationTokenSource();
        private readonly PictureBox qr = new PictureBox { Size = new Size(384, 384), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White };
        private readonly Label status = new Label { AutoSize = true, MaximumSize = new Size(430, 0) };
        private readonly TextBox link = new TextBox { ReadOnly = true, Width = 430 };
        private readonly Button copy = new Button { Text = "Копировать ссылку", AutoSize = true, Enabled = false };
        private readonly Button refresh = new Button { Text = "Новый QR-код", AutoSize = true };
        private readonly System.Windows.Forms.Timer timer = new System.Windows.Forms.Timer { Interval = 1000 };
        private DateTimeOffset expires;
        private bool creating;
        private bool resourcesDisposed;

        public PairingForm(GatewayControl gateway, Icon icon)
        {
            this.gateway = gateway;
            Text = "Gravity — подключить телефон";
            Icon = icon;
            AutoScaleMode = AutoScaleMode.Dpi;
            ClientSize = new Size(474, 640);
            MinimumSize = Size;
            MaximizeBox = false;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            StartPosition = FormStartPosition.CenterScreen;
            Font = new Font("Segoe UI", 10);
            var layout = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, Padding = new Padding(20), AutoScroll = true };
            layout.Controls.Add(new Label { AutoSize = true, MaximumSize = new Size(430, 0), Text = "1. Включите Tailscale на ПК и телефоне в одной сети.\n2. В Gravity на телефоне нажмите Scan QR.\nМожно также открыть или вставить pairing-ссылку." });
            qr.Margin = new Padding(23, 12, 0, 10);
            layout.Controls.Add(qr);
            layout.Controls.Add(status);
            layout.Controls.Add(link);
            var buttons = new FlowLayoutPanel { AutoSize = true, Width = 430 };
            buttons.Controls.Add(copy); buttons.Controls.Add(refresh);
            layout.Controls.Add(buttons);
            Controls.Add(layout);
            copy.Click += delegate {
                try { Clipboard.SetText(link.Text); status.Text = "Ссылка скопирована. Откройте её на телефоне или нажмите Paste Link в Gravity."; }
                catch { status.Text = "Буфер обмена занят. Повторите копирование."; }
            };
            refresh.Click += async delegate { await CreateAsync(); };
            Shown += async delegate { await CreateAsync(); };
            timer.Tick += delegate { UpdateExpiry(); };
            timer.Start();
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing && !resourcesDisposed) {
                resourcesDisposed = true;
                lifetime.Cancel(); timer.Stop(); timer.Dispose();
                if (qr.Image != null) { qr.Image.Dispose(); qr.Image = null; }
                lifetime.Dispose();
            }
            base.Dispose(disposing);
        }

        private void UpdateExpiry()
        {
            if (creating || expires == default(DateTimeOffset)) return;
            int seconds = Math.Max(0, (int)Math.Ceiling((expires - DateTimeOffset.UtcNow).TotalSeconds));
            copy.Enabled = seconds > 0;
            if (seconds == 0) {
                status.Text = "Приглашение истекло. Нажмите «Новый QR-код».";
                link.Clear();
                if (qr.Image != null) { qr.Image.Dispose(); qr.Image = null; }
            }
            else status.Text = "Одно подключение · осталось " + (seconds / 60) + ":" + (seconds % 60).ToString("00") + ". После подключения окно можно закрыть.";
        }

        private async Task CreateAsync()
        {
            if (creating) return;
            creating = true; refresh.Enabled = copy.Enabled = false;
            expires = default(DateTimeOffset); link.Clear();
            if (qr.Image != null) { qr.Image.Dispose(); qr.Image = null; }
            status.Text = "Создаю приглашение…";
            try {
                var invitation = await gateway.CreateInvitationAsync(lifetime.Token);
                if (IsDisposed) return;
                DateTimeOffset deadline;
                if (!DateTimeOffset.TryParse(invitation.ExpiresAt, CultureInfo.InvariantCulture, DateTimeStyles.RoundtripKind, out deadline) ||
                    invitation.URI == null || !invitation.URI.StartsWith("gravity://pair?", StringComparison.Ordinal))
                    throw new InvalidOperationException("Шлюз вернул некорректное приглашение.");
                using (var bytes = new MemoryStream(Convert.FromBase64String(invitation.PNG)))
                using (var image = Image.FromStream(bytes)) qr.Image = new Bitmap(image);
                link.Text = invitation.URI; expires = deadline;
            }
            catch (Exception error) {
                if (!IsDisposed) status.Text = error is InvalidOperationException ? error.Message : "Не удалось получить QR-код. Проверьте, что шлюз Gravity запущен.";
            }
            finally {
                creating = false;
                if (!IsDisposed) { refresh.Enabled = true; UpdateExpiry(); }
            }
        }
    }
}
