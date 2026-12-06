using System.ComponentModel;
using System.Windows;
using System.Windows.Forms;
using NexusReceiver.Models;
using NexusReceiver.Networking;
using NexusReceiver.Profiles;
using NexusReceiver.VirtualGamepad;

namespace NexusReceiver;

public partial class MainWindow : Window
{
    private readonly IVirtualGamepadBackend _backend;
    private readonly PairingSecurityService _security = new();
    private readonly NexusWebSocketServer _server;
    private readonly ProfileDatabase _db = new();
    private readonly NotifyIcon _trayIcon;
    private bool _minimizeToTray = true;
    private bool _exiting;

    public MainWindow()
    {
        InitializeComponent();

        var driverReport = DriverStatusService.Inspect();

        // Auto-select best available real Virtual Xbox 360 driver:
        // 1. Free open-source VIIPER (USB/IP) -> 2. LizardByte libvirtualhid -> 3. Diagnostic Loopback
        var viiper = new ViiperXboxBackend();
        if (viiper.Connect())
        {
            _backend = viiper;
        }
        else
        {
            viiper.Dispose();
            var vhid = new LibVirtualHidBackend();
            if (vhid.Connect())
            {
                _backend = vhid;
            }
            else
            {
                vhid.Dispose();
                var diag = new LoopbackDiagnosticBackend();
                diag.Connect();
                _backend = diag;
            }
        }

        TxtSidebarDriver.Text = $"{_backend.DisplayName}\n{_backend.StatusMessage}";

        _server = new NexusWebSocketServer(_backend, _security, timeoutMs: 500);
        _server.InputReceived += state => Dispatcher.Invoke(() => ViewTester.UpdateState(state, _server.ConnectedDevice));
        _server.ConnectionChanged += device => Dispatcher.Invoke(() =>
        {
            ViewDashboard.UpdateConnection(device, _backend);
            if (device is not null)
                _db.RecordConnection(device.DeviceName, device.RemoteIp, device.ConnectedAtUtc, 0);
        });
        _server.LogEvent += msg => Dispatcher.Invoke(() => ViewSettings.AppendLog(msg));

        ViewDashboard.Bind(_server, _security, _backend, driverReport);
        ViewSettings.Bind(_db, minimize => _minimizeToTray = minimize);

        string icoPath = Path.Combine(AppContext.BaseDirectory, "Assets", "nexus.ico");
        _trayIcon = new NotifyIcon
        {
            Text = "NEXUS Receiver v2.0",
            Icon = File.Exists(icoPath) ? new System.Drawing.Icon(icoPath) : System.Drawing.SystemIcons.Application,
            Visible = true
        };
        _trayIcon.DoubleClick += (_, _) => { Show(); WindowState = WindowState.Normal; Activate(); };
        var menu = new ContextMenuStrip();
        menu.Items.Add("Open NEXUS Receiver", null, (_, _) => { Show(); WindowState = WindowState.Normal; Activate(); });
        menu.Items.Add("Exit (Reset Virtual Controller)", null, (_, _) => { _exiting = true; ForceSafeShutdown(); System.Windows.Application.Current.Shutdown(); });
        _trayIcon.ContextMenuStrip = menu;
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (_minimizeToTray && !_exiting)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        ForceSafeShutdown();
        base.OnClosing(e);
    }

    public void ForceSafeShutdown()
    {
        _server.Stop();
        _backend.ResetNeutral();
        _backend.Dispose();
        _trayIcon.Visible = false;
        _trayIcon.Dispose();
    }

    private void NavDashboard_Click(object sender, RoutedEventArgs e)
    {
        ViewDashboard.Visibility = Visibility.Visible;
        ViewTester.Visibility = Visibility.Collapsed;
        ViewSettings.Visibility = Visibility.Collapsed;
    }

    private void NavTester_Click(object sender, RoutedEventArgs e)
    {
        ViewDashboard.Visibility = Visibility.Collapsed;
        ViewTester.Visibility = Visibility.Visible;
        ViewSettings.Visibility = Visibility.Collapsed;
    }

    private void NavSettings_Click(object sender, RoutedEventArgs e)
    {
        ViewDashboard.Visibility = Visibility.Collapsed;
        ViewTester.Visibility = Visibility.Collapsed;
        ViewSettings.Visibility = Visibility.Visible;
        ViewSettings.RefreshHistory();
    }
}
