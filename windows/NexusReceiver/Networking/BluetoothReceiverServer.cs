using System.IO.Ports;
using System.Text;
using System.Text.Json;
using NexusReceiver.Models;
using NexusReceiver.VirtualGamepad;

namespace NexusReceiver.Networking;

/// <summary>
/// Receives newline-delimited NEXUS v1 JSON packets over a Windows Bluetooth
/// Incoming COM Port (RFCOMM SPP), feeding the exact same virtual Xbox 360 backend
/// and safety watchdog as Wi-Fi WebSockets.
/// </summary>
public sealed class BluetoothReceiverServer : IDisposable
{
    private readonly IVirtualGamepadBackend _backend;
    private readonly InputWatchdog _watchdog;
    private SerialPort? _port;
    private CancellationTokenSource? _cts;
    private uint _lastSeq;

    public bool IsRunning { get; private set; }
    public string ActivePortName { get; private set; } = "";

    public event Action<GamepadInputState>? InputReceived;
    public event Action<ConnectedDeviceInfo?>? ConnectionChanged;
    public event Action<string>? LogEvent;

    public BluetoothReceiverServer(IVirtualGamepadBackend backend, int timeoutMs = 800)
    {
        _backend = backend;
        _watchdog = new InputWatchdog(backend, timeoutMs);
        _watchdog.SafetyResetTriggered += reason =>
        {
            InputReceived?.Invoke(GamepadInputState.Neutral);
            LogEvent?.Invoke($"[BT SAFETY] Neutral enforced: {reason}");
        };
    }

    public static string[] ListAvailableComPorts()
    {
        try { return SerialPort.GetPortNames().OrderBy(p => p).ToArray(); }
        catch { return Array.Empty<string>(); }
    }

    public void Start(string comPortName)
    {
        Stop();
        if (string.IsNullOrWhiteSpace(comPortName))
            throw new InvalidOperationException("Select a Windows Incoming Bluetooth COM port first.");

        _port = new SerialPort(comPortName, 115200, Parity.None, 8, StopBits.One)
        {
            Encoding = Encoding.UTF8,
            NewLine = "\n",
            ReadTimeout = 500
        };
        _port.Open();
        ActivePortName = comPortName;
        IsRunning = true;
        _lastSeq = 0;
        _cts = new CancellationTokenSource();
        LogEvent?.Invoke($"Bluetooth listener active on {comPortName} (RFCOMM SPP)");
        _ = Task.Run(() => ReadLoop(_cts.Token));
    }

    private void ReadLoop(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _port is { IsOpen: true })
        {
            try
            {
                string line = _port.ReadLine().Trim();
                if (string.IsNullOrEmpty(line)) continue;
                ProcessLine(line);
            }
            catch (TimeoutException) { /* idle */ }
            catch (Exception ex)
            {
                if (!ct.IsCancellationRequested)
                    LogEvent?.Invoke($"Bluetooth read ended: {ex.Message}");
                break;
            }
        }
        _watchdog.TriggerImmediateReset("Bluetooth listener closed");
        ConnectionChanged?.Invoke(null);
    }

    private void ProcessLine(string json)
    {
        WireEnvelope? env;
        try { env = JsonSerializer.Deserialize<WireEnvelope>(json); }
        catch { _watchdog.TriggerImmediateReset("Malformed Bluetooth JSON"); return; }

        if (env is null || env.Version != 1) return;

        if (env.Type == "pair_req")
        {
            string name = env.Payload.TryGetProperty("deviceName", out var dn) ? dn.GetString() ?? "Android (Bluetooth)" : "Android (Bluetooth)";
            _watchdog.Arm();
            ConnectionChanged?.Invoke(new ConnectedDeviceInfo
            {
                DeviceName = $"{name} [Bluetooth]",
                RemoteIp = ActivePortName,
                ConnectedAtUtc = DateTime.UtcNow
            });
            LogEvent?.Invoke($"Bluetooth paired with {name} on {ActivePortName}");
        }
        else if (env.Type == "input_state")
        {
            if (env.Sequence <= _lastSeq && _lastSeq != 0) return;
            _lastSeq = env.Sequence;
            try
            {
                var p = env.Payload;
                var state = new GamepadInputState(
                    p.GetProperty("buttons").GetUInt16(),
                    p.GetProperty("lx").GetSingle(),
                    p.GetProperty("ly").GetSingle(),
                    p.GetProperty("rx").GetSingle(),
                    p.GetProperty("ry").GetSingle(),
                    p.GetProperty("lt").GetSingle(),
                    p.GetProperty("rt").GetSingle()
                );
                if (!state.IsValid()) { _watchdog.TriggerImmediateReset("Invalid Bluetooth axis"); return; }
                _watchdog.Feed();
                _backend.SubmitState(state);
                InputReceived?.Invoke(state);
            }
            catch
            {
                _watchdog.TriggerImmediateReset("Malformed Bluetooth input_state");
            }
        }
    }

    public void Stop()
    {
        if (!IsRunning) return;
        IsRunning = false;
        _cts?.Cancel();
        _watchdog.TriggerImmediateReset("Bluetooth stopped");
        try { _port?.Close(); _port?.Dispose(); } catch { }
        _port = null;
        LogEvent?.Invoke("Bluetooth listener stopped.");
    }

    public void Dispose()
    {
        Stop();
        _watchdog.Dispose();
    }
}
