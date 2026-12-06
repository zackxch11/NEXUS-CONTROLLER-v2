using System.Windows.Controls;
using NexusReceiver.Models;

namespace NexusReceiver.ControllerTester;

public partial class ControllerTesterView : System.Windows.Controls.UserControl
{
    public ControllerTesterView() => InitializeComponent();

    public void UpdateState(GamepadInputState s, ConnectedDeviceInfo? dev)
    {
        TxtTelemetry.Text = $"Rate: {(dev?.InputRateHz ?? 0):F1} Hz | Latency: {(dev?.LatencyMs ?? 0):F1} ms | Buttons Mask: 0x{s.Buttons:X4}";

        Canvas.SetLeft(DotLeftStick, 71 + s.LeftX * 68);
        Canvas.SetTop(DotLeftStick, 71 - s.LeftY * 68);
        TxtLeftStick.Text = $"LX: {s.LeftX:F3}  LY: {s.LeftY:F3}";

        Canvas.SetLeft(DotRightStick, 71 + s.RightX * 68);
        Canvas.SetTop(DotRightStick, 71 - s.RightY * 68);
        TxtRightStick.Text = $"RX: {s.RightX:F3}  RY: {s.RightY:F3}";

        BarLt.Value = s.LeftTrigger * 100.0;
        TxtLt.Text = $"LT: {s.LeftTrigger * 100.0:F0}%";
        BarRt.Value = s.RightTrigger * 100.0;
        TxtRt.Text = $"RT: {s.RightTrigger * 100.0:F0}%";

        var flags = (XboxButtons)s.Buttons;
        TxtActiveButtons.Text = flags == XboxButtons.None ? "Pressed: None (Neutral)" : $"Pressed: {flags}";
    }
}
