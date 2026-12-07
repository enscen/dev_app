package com.utcbase64.remotemirror;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class AndroidRemoteMirrorApp extends JFrame {

    private static final int RELAY_PORT = 8765;

    private final JPanel rootPanel = new JPanel(new BorderLayout());
    private final JPanel qrScreen = new JPanel(new BorderLayout());
    private final JLabel statusLabel = new JLabel("Scan QR in Android app", SwingConstants.CENTER);
    private final JLabel hintLabel = new JLabel("USB đã bật debug sẽ tự pair lần sau | Phone HOST = show phone here", SwingConstants.CENTER);
    private final QrCodePanel qrCodePanel = new QrCodePanel();
    private final MirrorPanel mirrorPanel = new MirrorPanel();
    private final PcInputController pcInputController = new PcInputController();
    private final AdbTouchInjector adbTouchInjector = new AdbTouchInjector(this::setStatusFromAnyThread);
    private final AtomicReference<byte[]> pendingFrame = new AtomicReference<>();
    private final AtomicBoolean decoderRunning = new AtomicBoolean(false);
    private final AtomicInteger decodedFrames = new AtomicInteger();
    private final ExecutorService decoder = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "jpeg-decoder");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        return thread;
    });

    private WebSocketRelayServer relayServer;
    private AdbReverseHelper adbReverseHelper;
    private PcScreenBroadcaster pcScreenBroadcaster;
    private TrayIcon trayIcon;
    private long lastFpsTick = System.currentTimeMillis();
    private AppMode mode = AppMode.PAIRING;
    private PairingMode pairingMode = PairingMode.LAN;

    public AndroidRemoteMirrorApp() {
        super("Enscen Remote App");
        buildUi();
        startRelay();
        new Timer(1000, event -> updateFps()).start();
    }

    public static void main(String[] args) {
        closeOtherInstances();
        SwingUtilities.invokeLater(() -> new AndroidRemoteMirrorApp().setVisible(true));
    }

    private static void closeOtherInstances() {
        ProcessHandle currentProcess = ProcessHandle.current();
        long currentPid = currentProcess.pid();
        long parentPid = currentProcess.parent().map(ProcessHandle::pid).orElse(-1L);
        ProcessHandle.allProcesses()
                .filter(process -> process.pid() != currentPid)
                .filter(process -> process.pid() != parentPid)
                .filter(AndroidRemoteMirrorApp::isSameAppProcess)
                .forEach(process -> {
                    process.destroy();
                    process.onExit().completeOnTimeout(process, 1200, java.util.concurrent.TimeUnit.MILLISECONDS);
                });
    }

    private static boolean isSameAppProcess(ProcessHandle process) {
        String command = process.info().command().orElse("").replace('\\', '/').toLowerCase(Locale.US);
        return command.endsWith("/enscen remote app.exe")
                || command.endsWith("/android remote screen mirror.exe")
                || command.endsWith("/androidremotemirror.exe");
    }

    private void buildUi() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(320, 520));
        setSize(420, 720);
        setLocationRelativeTo(null);

        rootPanel.setBackground(new Color(188, 229, 178));
        qrScreen.setBackground(new Color(188, 229, 178));
        qrScreen.setBorder(BorderFactory.createEmptyBorder(36, 32, 36, 32));
        statusLabel.setForeground(new Color(52, 120, 42));
        statusLabel.setFont(statusLabel.getFont().deriveFont(18f));
        hintLabel.setForeground(new Color(52, 120, 42));
        hintLabel.setFont(hintLabel.getFont().deriveFont(13f));
        hintLabel.setText("Wireless: scan QR on same LAN/hotspot | USB only installs/auto-opens");

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.add(qrCodePanel, BorderLayout.CENTER);
        center.add(statusLabel, BorderLayout.SOUTH);
        qrScreen.add(center, BorderLayout.CENTER);

        JPanel modeButtons = new JPanel(new GridLayout(1, 3, 8, 0));
        modeButtons.setOpaque(false);
        JButton usbButton = new JButton("USB smooth");
        usbButton.setToolTipText("Highest FPS/lowest latency. Requires USB or wireless ADB.");
        usbButton.addActionListener(event -> launchSmoothMirrorMode());
        JButton lanButton = new JButton("Same Wi-Fi");
        lanButton.setToolTipText("Phone and PC are on the same Wi-Fi/hotspot/LAN.");
        lanButton.addActionListener(event -> showLanPairingQr());
        JButton internetButton = new JButton("Other IP");
        internetButton.setToolTipText("Different Wi-Fi/network. Use VPN/public/forwarded IP reachable from phone.");
        internetButton.addActionListener(event -> showExternalPairingQr());
        modeButtons.add(usbButton);
        modeButtons.add(lanButton);
        modeButtons.add(internetButton);
        qrScreen.add(modeButtons, BorderLayout.NORTH);
        qrScreen.add(hintLabel, BorderLayout.SOUTH);

        mirrorPanel.setBackground(Color.BLACK);
        mirrorPanel.setRelaySender(command -> {
            if (relayServer != null) {
                relayServer.sendToHost(command);
            }
            adbTouchInjector.handle(command);
        });

        rootPanel.add(qrScreen, BorderLayout.CENTER);
        setContentPane(rootPanel);
    }

    private void startRelay() {
        relayServer = new WebSocketRelayServer(
                RELAY_PORT,
                this::onFrameReceived,
                this::setStatusFromAnyThread,
                this::handleRemoteText
        );
        relayServer.start();
        adbReverseHelper = new AdbReverseHelper(RELAY_PORT, this::setStatusFromAnyThread, this::currentUsbPairingUri);
        adbReverseHelper.start();
        showPairingQr();
    }

    private void showPairingQr() {
        mode = AppMode.PAIRING;
        stopPcHostMode();
        String usbUrl = "ws://127.0.0.1:" + RELAY_PORT + "/remote";
        String lanUrl = "ws://" + findBestLocalIp() + ":" + RELAY_PORT + "/remote";
        String pairingUrl = currentPairingUrl();
        qrCodePanel.setText(currentPairingUri());
        statusLabel.setText("Scan QR bằng Android app");
        statusLabel.setText(pairingMode.label + ": " + pairingUrl);
        showPanel(qrScreen);
    }

    private String currentPairingUri() {
        String usbUrl = "ws://127.0.0.1:" + RELAY_PORT + "/remote";
        String lanUrl = "ws://" + findBestLocalIp() + ":" + RELAY_PORT + "/remote";
        String selectedUrl = currentPairingUrl();
        return "arm://pair?url=" + encodeQuery(usbUrl)
                + "&lan=" + encodeQuery(lanUrl)
                + "&selected=" + encodeQuery(selectedUrl)
                + "&prefer=" + encodeQuery(pairingMode.queryValue);
    }

    private String currentUsbPairingUri() {
        PairingMode previousMode = pairingMode;
        pairingMode = PairingMode.LAN;
        String uri = currentPairingUri();
        pairingMode = previousMode;
        return uri;
    }

    private String currentPairingUrl() {
        return switch (pairingMode) {
            case USB -> "ws://127.0.0.1:" + RELAY_PORT + "/remote";
            case LAN -> "ws://" + findBestLocalIp() + ":" + RELAY_PORT + "/remote";
            case EXTERNAL -> loadExternalEndpoint();
        };
    }

    private void showLanPairingQr() {
        pairingMode = PairingMode.LAN;
        hintLabel.setText("Same Wi-Fi/hotspot: scan QR. No USB needed after APK is installed.");
        showPairingQr();
    }

    private void showExternalPairingQr() {
        String input = JOptionPane.showInputDialog(
                this,
                "Enter reachable PC/VPN/public endpoint, for example ws://100.64.1.2:8765/remote",
                loadExternalEndpoint()
        );
        if (input == null) {
            return;
        }
        String endpoint = normalizeEndpoint(input);
        if (endpoint.isBlank()) {
            return;
        }
        saveExternalEndpoint(endpoint);
        pairingMode = PairingMode.EXTERNAL;
        hintLabel.setText("Different network: phone must reach this IP/port via VPN/public/port-forward.");
        showPairingQr();
    }

    private void launchSmoothMirrorMode() {
        hintLabel.setText("USB/wireless ADB smooth mode is highest FPS. Opening scrcpy mirror...");
        try {
            File appDir = new File(AndroidRemoteMirrorApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File root = appDir.isFile() ? appDir.getParentFile() : appDir;
            File imageDir = root == null ? null : root.getParentFile();
            File installDir = imageDir == null ? null : imageDir.getParentFile();
            File smoothExe = installDir == null ? null : new File(installDir, "Android Auto Screen Mirror\\Android Auto Screen Mirror.exe");
            if (smoothExe == null || !smoothExe.isFile()) {
                throw new IOException("Smooth mirror app not found");
            }
            new ProcessBuilder(smoothExe.getAbsolutePath())
                    .directory(smoothExe.getParentFile())
                    .start();
            setStatusFromAnyThread("USB smooth mode opening...");
        } catch (Exception e) {
            setStatusFromAnyThread("USB smooth mode unavailable: " + e.getMessage());
        }
    }

    private void showMirrorScreen() {
        if (mode != AppMode.PC_VIEWER) {
            mode = AppMode.PC_VIEWER;
            stopPcHostMode();
            setSize(460, 860);
            setLocationRelativeTo(null);
            showNormalWindow();
        }
        showPanel(mirrorPanel);
    }

    private void startPcHostMode() {
        if (mode != AppMode.PC_HOST) {
            mode = AppMode.PC_HOST;
            minimizeToTray();
        }
        if (pcScreenBroadcaster == null) {
            pcScreenBroadcaster = new PcScreenBroadcaster(bytes -> {
                if (relayServer != null) {
                    relayServer.sendBinaryToHost(bytes);
                }
            });
            pcScreenBroadcaster.start();
        }
    }

    private void stopPcHostMode() {
        if (pcScreenBroadcaster != null) {
            pcScreenBroadcaster.close();
            pcScreenBroadcaster = null;
        }
    }

    private void handleRemoteText(String text) {
        String normalized = text.toLowerCase(Locale.US).trim();
        if (normalized.startsWith("bye phone-viewer") || normalized.startsWith("stop pc-host")) {
            SwingUtilities.invokeLater(this::shutdownAfterPhoneViewerExit);
            return;
        }
        if (normalized.startsWith("hello phone-viewer") || normalized.contains(" phone-viewer")) {
            SwingUtilities.invokeLater(this::startPcHostMode);
            return;
        }
        if (normalized.startsWith("tap ") || normalized.startsWith("swipe ") || normalized.startsWith("move ")) {
            pcInputController.handle(text);
            return;
        }
        SwingUtilities.invokeLater(() -> statusLabel.setText(abbreviate(text, 80)));
    }

    private void shutdownAfterPhoneViewerExit() {
        stopPcHostMode();
        dispose();
        System.exit(0);
    }

    private void onFrameReceived(byte[] frameBytes) {
        if (mode != AppMode.PC_VIEWER) {
            SwingUtilities.invokeLater(this::showMirrorScreen);
        }
        pendingFrame.set(frameBytes);
        if (decoderRunning.compareAndSet(false, true)) {
            decoder.execute(this::decodeLoop);
        }
    }

    private void decodeLoop() {
        try {
            byte[] frameBytes;
            while ((frameBytes = pendingFrame.getAndSet(null)) != null) {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(frameBytes));
                if (image != null) {
                    decodedFrames.incrementAndGet();
                    SwingUtilities.invokeLater(() -> mirrorPanel.setFrame(image));
                }
            }
        } catch (IOException ignored) {
        } finally {
            decoderRunning.set(false);
            if (pendingFrame.get() != null && decoderRunning.compareAndSet(false, true)) {
                decoder.execute(this::decodeLoop);
            }
        }
    }

    private void updateFps() {
        int frames = decodedFrames.getAndSet(0);
        long now = System.currentTimeMillis();
        double seconds = Math.max(0.001, (now - lastFpsTick) / 1000.0);
        lastFpsTick = now;
        if (mode == AppMode.PC_VIEWER && frames > 0) {
            setTitle(String.format(Locale.US, "Enscen Remote App - %.1f FPS", frames / seconds));
        }
    }

    private void showPanel(JPanel panel) {
        rootPanel.removeAll();
        rootPanel.add(panel, BorderLayout.CENTER);
        rootPanel.revalidate();
        rootPanel.repaint();
    }

    private void showNormalWindow() {
        setVisible(true);
        setExtendedState(getExtendedState() & ~JFrame.ICONIFIED);
        toFront();
        requestFocus();
    }

    private void minimizeToTray() {
        if (!SystemTray.isSupported()) {
            setState(JFrame.ICONIFIED);
            return;
        }
        try {
            if (trayIcon == null) {
                BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = image.createGraphics();
                graphics.setColor(new Color(78, 160, 61));
                graphics.fillOval(1, 1, 14, 14);
                graphics.dispose();
                trayIcon = new TrayIcon(image, "Enscen Remote App");
                trayIcon.setImageAutoSize(true);
                trayIcon.addActionListener(event -> showNormalWindow());
                SystemTray.getSystemTray().add(trayIcon);
            }
            trayIcon.displayMessage("Enscen Remote App", "PC Host is running. Double-click tray icon to open.", TrayIcon.MessageType.INFO);
            setVisible(false);
        } catch (Exception e) {
            setState(JFrame.ICONIFIED);
        }
    }

    private void setStatusFromAnyThread(String message) {
        SwingUtilities.invokeLater(() -> {
            if (mode == AppMode.PAIRING) {
                statusLabel.setText(abbreviate(message, 80));
            }
        });
    }

    private String findBestLocalIp() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return "127.0.0.1";
            }
            java.util.List<IpCandidate> candidates = new java.util.ArrayList<>();
            for (NetworkInterface networkInterface : java.util.Collections.list(interfaces)) {
                if (!isUsableInterface(networkInterface)) {
                    continue;
                }
                for (java.net.InetAddress address : java.util.Collections.list(networkInterface.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        String ip = address.getHostAddress();
                        candidates.add(new IpCandidate(ip, scoreLocalIp(networkInterface, ip)));
                    }
                }
            }
            return candidates.stream()
                    .min(Comparator.comparingInt(IpCandidate::score))
                    .map(IpCandidate::address)
                    .orElse("127.0.0.1");
        } catch (IOException e) {
            return "127.0.0.1";
        }
    }

    private boolean isUsableInterface(NetworkInterface networkInterface) {
        try {
            return networkInterface.isUp() && !networkInterface.isLoopback() && !networkInterface.isVirtual();
        } catch (IOException e) {
            return false;
        }
    }

    private int scoreLocalIp(NetworkInterface networkInterface, String ip) {
        String name = (networkInterface.getName() + " " + networkInterface.getDisplayName()).toLowerCase(Locale.US);
        int score = isPrivateLanIp(ip) ? 0 : 100;
        if (name.contains("wi-fi") || name.contains("wifi") || name.contains("wlan")) {
            score -= 20;
        }
        if (name.contains("ethernet") || name.startsWith("eth") || name.contains(" lan")) {
            score -= 10;
        }
        if (name.contains("tailscale") || name.contains("zerotier") || name.contains("wireguard")
                || name.contains("wintun") || name.contains("docker") || name.contains("vmware")
                || name.contains("virtualbox") || name.contains("hyper-v") || name.contains("wsl")) {
            score += 200;
        }
        return score;
    }

    private boolean isPrivateLanIp(String ip) {
        if (ip.startsWith("10.") || ip.startsWith("192.168.")) {
            return true;
        }
        if (!ip.startsWith("172.")) {
            return false;
        }
        String[] parts = ip.split("\\.");
        if (parts.length < 2) {
            return false;
        }
        try {
            int second = Integer.parseInt(parts[1]);
            return second >= 16 && second <= 31;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String loadExternalEndpoint() {
        String saved = System.getProperty("enscen.remote.endpoint", "").trim();
        if (saved.isBlank()) {
            saved = new File(new File(System.getProperty("user.home"), ".android-remote-screen-mirror"), "external-endpoint.txt").isFile()
                    ? readExternalEndpointFile()
                    : "";
        }
        if (!saved.isBlank()) {
            return normalizeEndpoint(saved);
        }
        return "ws://PUBLIC_OR_VPN_IP:" + RELAY_PORT + "/remote";
    }

    private String readExternalEndpointFile() {
        File file = new File(new File(System.getProperty("user.home"), ".android-remote-screen-mirror"), "external-endpoint.txt");
        try {
            return java.nio.file.Files.readString(file.toPath()).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private void saveExternalEndpoint(String endpoint) {
        File file = new File(new File(System.getProperty("user.home"), ".android-remote-screen-mirror"), "external-endpoint.txt");
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
        }
        try {
            java.nio.file.Files.writeString(file.toPath(), endpoint);
        } catch (IOException e) {
            setStatusFromAnyThread("Could not save endpoint: " + e.getMessage());
        }
    }

    private String normalizeEndpoint(String value) {
        String endpoint = Objects.toString(value, "").trim().trim().replace("\\", "/");
        if (endpoint.isBlank()) {
            return "";
        }
        if (!endpoint.startsWith("ws://") && !endpoint.startsWith("wss://")) {
            endpoint = "ws://" + endpoint;
        }
        endpoint = endpoint.replaceAll("/+$", "");
        String scheme = endpoint.startsWith("wss://") ? "wss://" : "ws://";
        String withoutScheme = endpoint.substring(scheme.length());
        int slashIndex = withoutScheme.indexOf('/');
        String hostPort = slashIndex >= 0 ? withoutScheme.substring(0, slashIndex) : withoutScheme;
        String path = slashIndex >= 0 ? withoutScheme.substring(slashIndex) : "";
        if (!hostPort.matches("^[^/:]+:\\d+$")) {
            hostPort = hostPort.replaceAll(":\\d+$", "") + ":" + RELAY_PORT;
        }
        if (!path.endsWith("/remote")) {
            path = path.replaceAll("/+$", "") + "/remote";
        }
        return scheme + hostPort + path;
    }

    @Override
    public void dispose() {
        if (relayServer != null) {
            relayServer.close();
        }
        if (adbReverseHelper != null) {
            adbReverseHelper.close();
        }
        adbTouchInjector.close();
        stopPcHostMode();
        if (trayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(trayIcon);
        }
        decoder.shutdownNow();
        super.dispose();
    }

    private static String encodeQuery(String value) {
        return value.replace(":", "%3A").replace("/", "%2F");
    }

    private static String abbreviate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return Objects.toString(value, "");
        }
        return value.substring(0, Math.max(0, maxLength - 3)) + "...";
    }

    private enum AppMode {
        PAIRING,
        PC_VIEWER,
        PC_HOST
    }

    private enum PairingMode {
        USB("USB ADB", "usb"),
        LAN("Same Wi-Fi", "lan"),
        EXTERNAL("Other network", "external");

        private final String label;
        private final String queryValue;

        PairingMode(String label, String queryValue) {
            this.label = label;
            this.queryValue = queryValue;
        }
    }

    private record IpCandidate(String address, int score) {
    }

    private static final class AdbReverseHelper implements AutoCloseable {
        private final int port;
        private final java.util.function.Consumer<String> onStatus;
        private final java.util.function.Supplier<String> pairingUriSupplier;
        private final Properties pairedDevices = new Properties();
        private final Set<String> connectedSerials = new HashSet<>();
        private final File storeFile;
        private volatile boolean running;
        private Thread thread;

        private AdbReverseHelper(int port, java.util.function.Consumer<String> onStatus, java.util.function.Supplier<String> pairingUriSupplier) {
            this.port = port;
            this.onStatus = onStatus;
            this.pairingUriSupplier = pairingUriSupplier;
            this.storeFile = new File(new File(System.getProperty("user.home"), ".android-remote-screen-mirror"), "paired-devices.properties");
            loadPairedDevices();
        }

        private void start() {
            running = true;
            thread = new Thread(this::loop, "adb-reverse-helper");
            thread.setDaemon(true);
            thread.start();
        }

        private void loop() {
            while (running) {
                try {
                    PathInfo pathInfo = resolveAdb();
                    if (pathInfo == null) {
                        onStatus.accept("ADB not found; LAN QR still works");
                        sleep(5000);
                        continue;
                    }
                    CommandResult devices = run(pathInfo, "devices");
                    java.util.List<String> serials = devices.output.lines()
                            .map(String::trim)
                            .filter(line -> line.matches("^[^\\s]+\\s+device\\b.*"))
                            .map(line -> line.split("\\s+")[0])
                            .toList();
                    if (!serials.isEmpty()) {
                        Set<String> currentSerials = new HashSet<>(serials);
                        for (String serial : serials) {
                            CommandResult reverse = run(pathInfo, "-s", serial, "reverse", "tcp:" + port, "tcp:" + port);
                            if (reverse.exitCode == 0) {
                                rememberDevice(pathInfo, serial);
                                autoOpenAndroidApp(pathInfo, serial, !connectedSerials.contains(serial));
                            } else {
                                onStatus.accept("ADB reverse failed: " + serial);
                            }
                        }
                        connectedSerials.clear();
                        connectedSerials.addAll(currentSerials);
                    } else {
                        connectedSerials.clear();
                        onStatus.accept("Waiting for USB or LAN scan");
                    }
                } catch (Exception e) {
                    onStatus.accept("ADB helper: " + e.getMessage());
                }
                sleep(5000);
            }
        }

        private void rememberDevice(PathInfo pathInfo, String serial) {
            if (pairedDevices.getProperty(serial) != null) {
                return;
            }
            String model = "Android";
            try {
                CommandResult result = run(pathInfo, "-s", serial, "shell", "getprop", "ro.product.model");
                if (result.exitCode == 0 && !result.output.isBlank()) {
                    model = result.output.strip();
                }
            } catch (Exception ignored) {
            }
            pairedDevices.setProperty(serial, model);
            savePairedDevices();
        }

        private void autoOpenAndroidApp(PathInfo pathInfo, String serial, boolean newlyConnected) throws IOException, InterruptedException {
            if (!newlyConnected) {
                onStatus.accept("Wireless ready - remembered phone: " + pairedDevices.getProperty(serial, serial));
                return;
            }
            String uri = escapeShellArg(pairingUriSupplier.get());
            CommandResult launch = run(
                    pathInfo,
                    "-s", serial,
                    "shell", "am", "start",
                    "-n", "com.utcbase64.remotehost/.MainActivity",
                    "-a", "android.intent.action.VIEW",
                    "-d", uri
            );
            onStatus.accept(launch.exitCode == 0
                    ? "Wireless auto-paired: " + pairedDevices.getProperty(serial, serial)
                    : "USB ready - open Android app or scan QR");
        }

        private String escapeShellArg(String value) {
            return value.replace("&", "\\&");
        }

        private void loadPairedDevices() {
            if (!storeFile.isFile()) {
                return;
            }
            try (FileInputStream input = new FileInputStream(storeFile)) {
                pairedDevices.load(input);
            } catch (IOException ignored) {
            }
        }

        private void savePairedDevices() {
            File parent = storeFile.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            try (FileOutputStream output = new FileOutputStream(storeFile)) {
                pairedDevices.store(output, "Enscen Remote App paired ADB devices");
            } catch (IOException ignored) {
            }
        }

        private PathInfo resolveAdb() {
            java.util.List<File> roots = new java.util.ArrayList<>();
            roots.add(new File(System.getProperty("user.dir")));
            try {
                File codeLocation = new File(AndroidRemoteMirrorApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                File appDirectory = codeLocation.isFile() ? codeLocation.getParentFile() : codeLocation;
                if (appDirectory != null) {
                    roots.add(appDirectory);
                    File imageDirectory = appDirectory.getParentFile();
                    if (imageDirectory != null) {
                        roots.add(imageDirectory);
                    }
                }
            } catch (Exception ignored) {
            }

            for (File root : roots) {
                File bundled = new File(root, "platform-tools\\adb.exe");
                if (bundled.isFile()) {
                    return new PathInfo(bundled.getAbsolutePath(), bundled.getParentFile());
                }
            }

            File toolchain = new File("D:\\codex-android-toolchain\\android-sdk\\platform-tools\\adb.exe");
            if (toolchain.isFile()) {
                return new PathInfo(toolchain.getAbsolutePath(), toolchain.getParentFile());
            }
            return new PathInfo("adb.exe", null);
        }

        private CommandResult run(PathInfo pathInfo, String... args) throws IOException, InterruptedException {
            java.util.List<String> command = new java.util.ArrayList<>();
            command.add(pathInfo.executable);
            java.util.Collections.addAll(command, args);
            ProcessBuilder builder = new ProcessBuilder(command);
            if (pathInfo.directory != null) {
                builder.directory(pathInfo.directory);
            }
            builder.redirectErrorStream(true);
            Process process = builder.start();
            boolean finished = process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new CommandResult(-1, "timeout");
            }
            return new CommandResult(process.exitValue(), readAll(process.getInputStream()));
        }

        private String readAll(InputStream input) throws IOException {
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
        }

        private void sleep(long millis) {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void close() {
            running = false;
            if (thread != null) {
                thread.interrupt();
            }
        }

        private record PathInfo(String executable, java.io.File directory) {
        }

        private record CommandResult(int exitCode, String output) {
        }
    }

    private static final class AdbTouchInjector implements AutoCloseable {
        private final java.util.function.Consumer<String> onStatus;
        private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "adb-touch-injector");
            thread.setDaemon(true);
            return thread;
        });
        private volatile PathInfo adbPath;
        private volatile String serial;
        private volatile int displayWidth;
        private volatile int displayHeight;
        private volatile long displayLoadedAt;
        private volatile boolean accessibilityEnabled;
        private volatile long accessibilityCheckedAt;

        private AdbTouchInjector(java.util.function.Consumer<String> onStatus) {
            this.onStatus = onStatus;
        }

        private void handle(String command) {
            executor.execute(() -> inject(command));
        }

        private void inject(String command) {
            try {
                String[] parts = command.trim().split("\\s+");
                if (parts.length == 0 || parts[0].isBlank()) {
                    return;
                }
                String type = parts[0].toUpperCase(Locale.US);
                if ("KEY".equals(type) && parts.length >= 2) {
                    Integer keyCode = keyCodeFor(parts[1]);
                    if (keyCode != null && ensureSerial()) {
                        runAdb("-s", serial, "shell", "input", "keyevent", String.valueOf(keyCode));
                    }
                    return;
                }
                if ("NOTIFICATIONS".equals(type)) {
                    if (ensureSerial()) {
                        runAdb("-s", serial, "shell", "cmd", "statusbar", "expand-notifications");
                    }
                    return;
                }
                if (isRemoteAccessibilityEnabled()) {
                    return;
                }
                if (parts.length < 3 || !ensureDisplay()) {
                    return;
                }
                if ("TAP".equals(type)) {
                    int x = toX(parse(parts[1]));
                    int y = toY(parse(parts[2]));
                    runAdb("-s", serial, "shell", "input", "tap", String.valueOf(x), String.valueOf(y));
                } else if ("SWIPE".equals(type) && parts.length >= 6) {
                    int startX = toX(parse(parts[1]));
                    int startY = toY(parse(parts[2]));
                    int endX = toX(parse(parts[3]));
                    int endY = toY(parse(parts[4]));
                    int duration = Math.max(80, Math.min(1200, Integer.parseInt(parts[5])));
                    runAdb("-s", serial, "shell", "input", "swipe",
                            String.valueOf(startX), String.valueOf(startY),
                            String.valueOf(endX), String.valueOf(endY),
                            String.valueOf(duration));
                }
            } catch (Exception e) {
                onStatus.accept("ADB touch skipped: " + e.getMessage());
            }
        }

        private Integer keyCodeFor(String keyName) {
            String normalized = keyName.toUpperCase(Locale.US);
            return switch (normalized) {
                case "BACK", "4" -> 4;
                case "HOME", "3" -> 3;
                case "FORWARD", "125" -> 125;
                case "APP_SWITCH", "RECENTS", "187" -> 187;
                default -> null;
            };
        }

        private boolean isRemoteAccessibilityEnabled() throws IOException, InterruptedException {
            long now = System.currentTimeMillis();
            if (now - accessibilityCheckedAt < 5000L) {
                return accessibilityEnabled;
            }
            accessibilityCheckedAt = now;
            if (!ensureSerial()) {
                accessibilityEnabled = false;
                return false;
            }
            CommandResult result = runAdb("-s", serial, "shell", "settings", "get", "secure", "enabled_accessibility_services");
            String output = result.output.toLowerCase(Locale.US);
            accessibilityEnabled = output.contains("com.utcbase64.remotehost") && output.contains("remoteinputaccessibilityservice");
            return accessibilityEnabled;
        }

        private boolean ensureDisplay() throws IOException, InterruptedException {
            long now = System.currentTimeMillis();
            if (displayWidth > 0 && displayHeight > 0 && now - displayLoadedAt < 3000L) {
                return true;
            }
            if (!ensureSerial()) {
                onStatus.accept("ADB touch needs USB/wireless debugging");
                return false;
            }
            CommandResult result = runAdb("-s", serial, "shell", "wm", "size");
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)x(\\d+)").matcher(result.output);
            if (matcher.find()) {
                displayWidth = Integer.parseInt(matcher.group(1));
                displayHeight = Integer.parseInt(matcher.group(2));
                displayLoadedAt = now;
                return true;
            }
            return false;
        }

        private boolean ensureSerial() throws IOException, InterruptedException {
            if (adbPath == null) {
                adbPath = resolveAdb();
            }
            if (adbPath == null) {
                return false;
            }
            CommandResult result = runAdb("devices");
            java.util.Optional<String> found = result.output.lines()
                    .map(String::trim)
                    .filter(line -> line.matches("^[^\\s]+\\s+device\\b.*"))
                    .map(line -> line.split("\\s+")[0])
                    .filter(value -> !value.equalsIgnoreCase("emulator-5554"))
                    .findFirst();
            serial = found.orElse(null);
            return serial != null;
        }

        private int toX(double ratio) {
            return (int) Math.round(clamp(ratio) * Math.max(1, displayWidth - 1));
        }

        private int toY(double ratio) {
            return (int) Math.round(clamp(ratio) * Math.max(1, displayHeight - 1));
        }

        private double parse(String value) {
            return clamp(Double.parseDouble(value));
        }

        private double clamp(double value) {
            return Math.max(0.0, Math.min(1.0, value));
        }

        private CommandResult runAdb(String... args) throws IOException, InterruptedException {
            PathInfo pathInfo = adbPath;
            if (pathInfo == null) {
                throw new IOException("adb not found");
            }
            java.util.List<String> command = new java.util.ArrayList<>();
            command.add(pathInfo.executable);
            java.util.Collections.addAll(command, args);
            ProcessBuilder builder = new ProcessBuilder(command);
            if (pathInfo.directory != null) {
                builder.directory(pathInfo.directory);
            }
            builder.redirectErrorStream(true);
            Process process = builder.start();
            boolean finished = process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new CommandResult(-1, "timeout");
            }
            return new CommandResult(process.exitValue(), new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim());
        }

        private PathInfo resolveAdb() {
            java.util.List<File> roots = new java.util.ArrayList<>();
            roots.add(new File(System.getProperty("user.dir")));
            try {
                File codeLocation = new File(AndroidRemoteMirrorApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                File appDirectory = codeLocation.isFile() ? codeLocation.getParentFile() : codeLocation;
                if (appDirectory != null) {
                    roots.add(appDirectory);
                    File imageDirectory = appDirectory.getParentFile();
                    if (imageDirectory != null) {
                        roots.add(imageDirectory);
                    }
                }
            } catch (Exception ignored) {
            }
            for (File root : roots) {
                File bundled = new File(root, "platform-tools\\adb.exe");
                if (bundled.isFile()) {
                    return new PathInfo(bundled.getAbsolutePath(), bundled.getParentFile());
                }
            }
            File toolchain = new File("D:\\codex-android-toolchain\\android-sdk\\platform-tools\\adb.exe");
            if (toolchain.isFile()) {
                return new PathInfo(toolchain.getAbsolutePath(), toolchain.getParentFile());
            }
            return new PathInfo("adb.exe", null);
        }

        @Override
        public void close() {
            executor.shutdownNow();
        }

        private record PathInfo(String executable, java.io.File directory) {
        }

        private record CommandResult(int exitCode, String output) {
        }
    }

    private static final class MirrorPanel extends JPanel {
        private volatile BufferedImage frame;
        private volatile Rectangle imageRect = new Rectangle(0, 0, 1, 1);
        private RelaySender relaySender;
        private Point pressPoint;
        private long pressAt;

        private MirrorPanel() {
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (relaySender == null) {
                        return;
                    }
                    int button = e.getButton();
                    if (button == MouseEvent.BUTTON2) {
                        sendCommand("NOTIFICATIONS");
                        pressPoint = null;
                        return;
                    }
                    if (button == MouseEvent.BUTTON3 || button == 4) {
                        sendCommand("KEY BACK");
                        pressPoint = null;
                        return;
                    }
                    if (button == 5) {
                        sendCommand("KEY FORWARD");
                        pressPoint = null;
                        return;
                    }
                    if (button != MouseEvent.BUTTON1) {
                        pressPoint = null;
                        return;
                    }
                    pressPoint = e.getPoint();
                    pressAt = System.currentTimeMillis();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (relaySender == null || pressPoint == null || e.getButton() != MouseEvent.BUTTON1) {
                        return;
                    }
                    Point releasePoint = e.getPoint();
                    double distance = pressPoint.distance(releasePoint);
                    if (distance < 8) {
                        double[] tap = toRatios(releasePoint);
                        sendCommand(String.format(Locale.US, "TAP %.5f %.5f", tap[0], tap[1]));
                    } else {
                        double[] start = toRatios(pressPoint);
                        double[] end = toRatios(releasePoint);
                        long duration = Math.max(80, Math.min(900, System.currentTimeMillis() - pressAt));
                        sendCommand(String.format(Locale.US, "SWIPE %.5f %.5f %.5f %.5f %d", start[0], start[1], end[0], end[1], duration));
                    }
                    pressPoint = null;
                }
            };
            addMouseListener(mouse);
            addMouseWheelListener(e -> {
                if (relaySender == null || e.getWheelRotation() == 0) {
                    return;
                }
                double[] anchor = toRatios(e.getPoint());
                int notches = Math.min(4, Math.max(1, Math.abs(e.getWheelRotation())));
                double distance = Math.min(0.58, 0.30 + notches * 0.07);
                double startY;
                double endY;
                if (e.getWheelRotation() > 0) {
                    startY = clamp(anchor[1] + distance / 2.0);
                    endY = clamp(anchor[1] - distance / 2.0);
                } else {
                    startY = clamp(anchor[1] - distance / 2.0);
                    endY = clamp(anchor[1] + distance / 2.0);
                }
                sendCommand(String.format(Locale.US, "SWIPE %.5f %.5f %.5f %.5f %d", anchor[0], startY, anchor[0], endY, 180));
            });
        }

        private void sendCommand(String command) {
            RelaySender sender = relaySender;
            if (sender != null) {
                sender.send(command);
            }
        }

        private void setRelaySender(RelaySender relaySender) {
            this.relaySender = relaySender;
        }

        private void setFrame(BufferedImage frame) {
            this.frame = frame;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            BufferedImage currentFrame = frame;
            if (currentFrame == null) {
                graphics.setColor(new Color(28, 28, 28));
                graphics.fillRect(0, 0, getWidth(), getHeight());
                graphics.setColor(Color.WHITE);
                graphics.drawString("Waiting for Android screen...", 24, 36);
                return;
            }

            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            Rectangle rect = calculateImageRect(currentFrame.getWidth(), currentFrame.getHeight(), getWidth(), getHeight());
            imageRect = rect;
            g2.setColor(Color.BLACK);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.drawImage(currentFrame.getScaledInstance(rect.width, rect.height, Image.SCALE_FAST), rect.x, rect.y, null);
            g2.dispose();
        }

        private Rectangle calculateImageRect(int imageWidth, int imageHeight, int panelWidth, int panelHeight) {
            double imageAspect = (double) imageWidth / Math.max(1, imageHeight);
            double panelAspect = (double) panelWidth / Math.max(1, panelHeight);
            int width;
            int height;
            if (panelAspect > imageAspect) {
                height = panelHeight;
                width = (int) Math.round(height * imageAspect);
            } else {
                width = panelWidth;
                height = (int) Math.round(width / imageAspect);
            }
            int x = (panelWidth - width) / 2;
            int y = (panelHeight - height) / 2;
            return new Rectangle(x, y, Math.max(1, width), Math.max(1, height));
        }

        private double[] toRatios(Point point) {
            Rectangle rect = Objects.requireNonNullElse(imageRect, new Rectangle(0, 0, Math.max(1, getWidth()), Math.max(1, getHeight())));
            double x = (point.x - rect.x) / (double) Math.max(1, rect.width);
            double y = (point.y - rect.y) / (double) Math.max(1, rect.height);
            return new double[]{clamp(x), clamp(y)};
        }

        private double clamp(double value) {
            return Math.max(0.0, Math.min(1.0, value));
        }
    }

    private interface RelaySender {
        void send(String command);
    }
}
