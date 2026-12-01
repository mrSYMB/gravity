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
        private readonly Panel qrHost = new Panel { Dock = DockStyle.Fill, BackColor = Color.White, MinimumSize = new Size(180, 180) };
        private readonly PictureBox qr = new PictureBox { SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White };
        private readonly Label status = new Label { AutoSize = true, MaximumSize = new Size(440, 0) };
        private readonly TextBox link = new TextBox { ReadOnly = true, Dock = DockStyle.Fill };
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
            ClientSize = new Size(516, 680);
            MinimumSize = new Size(420, 560);
            MaximizeBox = false;
            MinimizeBox = false;
            FormBorderStyle = FormBorderStyle.Sizable;
            StartPosition = FormStartPosition.CenterScreen;
            Font = new Font("Segoe UI", 10);

            var layout = new TableLayoutPanel {
                Dock = DockStyle.Fill,
                ColumnCount = 1,
                RowCount = 5,
                Padding = new Padding(20),
            };
            layout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            layout.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
            layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));

            var intro = new Label {
                AutoSize = true,
                MaximumSize = new Size(440, 0),
                Text = "1. Включите Tailscale на ПК и телефоне в одной сети.\n2. В Gravity на телефоне нажмите Scan QR.\nМожно также открыть или вставить pairing-ссылку.",
            };
            layout.Controls.Add(intro, 0, 0);

            qrHost.Margin = new Padding(0, 12, 0, 10);
            qrHost.Controls.Add(qr);
            qrHost.Layout += delegate { FitQr(); };
            layout.Controls.Add(qrHost, 0, 1);

            layout.Controls.Add(status, 0, 2);
            layout.Controls.Add(link, 0, 3);

            var buttons = new FlowLayoutPanel { AutoSize = true, Dock = DockStyle.Fill, WrapContents = true };
            buttons.Controls.Add(copy);
            buttons.Controls.Add(refresh);
            layout.Controls.Add(buttons, 0, 4);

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

        protected override void OnLoad(EventArgs e)
        {
            base.OnLoad(e);
            FitToWorkingArea();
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

        private void FitToWorkingArea()
        {
            Rectangle area = Screen.FromControl(this).WorkingArea;
            int chrome = Height - ClientSize.Height;
            int maxWidth = Math.Max(MinimumSize.Width, area.Width - 40);
            int maxHeight = Math.Max(MinimumSize.Height, area.Height - chrome - 20);
            ClientSize = new Size(Math.Min(ClientSize.Width, maxWidth), Math.Min(ClientSize.Height, maxHeight));
            FitQr();
        }

        private void FitQr()
        {
            if (qrHost.ClientSize.Width < 1 || qrHost.ClientSize.Height < 1) return;
            int maximum = (int)Math.Round(384.0 * qrHost.DeviceDpi / 96.0);
            int side = Math.Min(maximum, Math.Min(qrHost.ClientSize.Width, qrHost.ClientSize.Height));
            side = Math.Max(1, side);
            qr.Bounds = new Rectangle(
                Math.Max(0, (qrHost.ClientSize.Width - side) / 2),
                Math.Max(0, (qrHost.ClientSize.Height - side) / 2),
                side,
                side);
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
                FitQr();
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
