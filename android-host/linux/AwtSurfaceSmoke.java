import java.awt.GraphicsEnvironment;
import java.awt.GraphicsDevice;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/** Runtime gate: verifies that the bundled Linux JVM can create a visible Swing window on Android's embedded X11 display. */
public final class AwtSurfaceSmoke {
    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Linux AWT reports headless mode");
        }

        GraphicsDevice device = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice();
        CountDownLatch shown = new CountDownLatch(1);
        JFrame[] frame = new JFrame[1];

        SwingUtilities.invokeAndWait(() -> {
            JFrame window = new JFrame("GeoGebra Classic 5 — AWT display test");
            window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            JLabel label = new JLabel(
                    "Linux ARM64 Java 17 · Swing/AWT connected to Android Surface",
                    SwingConstants.CENTER);
            window.add(label);
            window.setSize(720, 180);
            window.setLocationRelativeTo(null);
            window.setVisible(true);
            frame[0] = window;
            shown.countDown();
        });

        if (!shown.await(5, TimeUnit.SECONDS) || frame[0] == null || !frame[0].isShowing()) {
            throw new IllegalStateException("Swing window did not become visible");
        }

        // Keep the real native window present long enough for the Surface renderer
        // to receive and composite at least one frame.
        Thread.sleep(1200);
        System.out.println("AWT_SURFACE_SMOKE_PASS display=" + device.getIDstring()
                + " bounds=" + device.getDefaultConfiguration().getBounds());

        SwingUtilities.invokeAndWait(() -> frame[0].dispose());
    }
}
