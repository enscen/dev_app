package com.utcbase64.remotemirror;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.function.Consumer;

public final class WebSocketRelayServer implements Closeable {

    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private final int port;
    private final Consumer<byte[]> onBinaryFrame;
    private final Consumer<String> onStatus;
    private final Consumer<String> onTextFrame;
    private volatile boolean running;
    private volatile ClientConnection phoneHostConnection;
    private volatile ClientConnection phoneViewerConnection;
    private ServerSocket serverSocket;

    public WebSocketRelayServer(int port, Consumer<byte[]> onBinaryFrame, Consumer<String> onStatus, Consumer<String> onTextFrame) {
        this.port = port;
        this.onBinaryFrame = onBinaryFrame;
        this.onStatus = onStatus;
        this.onTextFrame = onTextFrame;
    }

    public void start() {
        running = true;
        Thread thread = new Thread(this::runServer, "remote-relay-server");
        thread.setDaemon(true);
        thread.start();
    }

    public void sendToHost(String command) {
        ClientConnection host = phoneHostConnection;
        if (host != null) {
            host.sendText(command);
        }
    }

    public void sendBinaryToHost(byte[] bytes) {
        ClientConnection viewer = phoneViewerConnection;
        if (viewer != null) {
            viewer.sendBinary(bytes);
        }
    }

    private void runServer() {
        try (ServerSocket nextServerSocket = new ServerSocket(port)) {
            serverSocket = nextServerSocket;
            onStatus.accept("Scan QR in Android app");
            while (running) {
                Socket socket = nextServerSocket.accept();
                socket.setTcpNoDelay(true);
                Thread clientThread = new Thread(() -> handleClient(socket), "remote-client");
                clientThread.setDaemon(true);
                clientThread.start();
            }
        } catch (IOException e) {
            if (running) {
                onStatus.accept("Relay error: " + e.getMessage());
            }
        }
    }

    private void handleClient(Socket socket) {
        ClientConnection connection = null;
        try {
            connection = new ClientConnection(socket);
            connection.handshake();
            register(connection);
            connection.readLoop();
        } catch (IOException e) {
            onStatus.accept("Disconnected: " + e.getMessage());
        } finally {
            unregister(connection);
            if (connection != null) {
                connection.close();
            } else {
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void register(ClientConnection connection) {
        if (connection.role == Role.PHONE_VIEWER) {
            phoneViewerConnection = connection;
            onStatus.accept("Android viewer connected");
        } else {
            phoneHostConnection = connection;
            onStatus.accept("Android host connected");
        }
    }

    private void unregister(ClientConnection connection) {
        if (connection == null) {
            return;
        }
        if (phoneHostConnection == connection) {
            phoneHostConnection = null;
        }
        if (phoneViewerConnection == connection) {
            phoneViewerConnection = null;
        }
    }

    @Override
    public void close() {
        running = false;
        ClientConnection host = phoneHostConnection;
        ClientConnection viewer = phoneViewerConnection;
        if (host != null) {
            host.close();
        }
        if (viewer != null) {
            viewer.close();
        }
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
    }

    private final class ClientConnection implements Closeable {
        private final Socket socket;
        private OutputStream output;
        private Role role = Role.PHONE_HOST;

        private ClientConnection(Socket socket) {
            this.socket = socket;
        }

        private void handshake() throws IOException {
            DataInputStream input = new DataInputStream(socket.getInputStream());
            String header = readHttpHeader(input);
            role = detectRole(header);
            String key = header.lines()
                    .filter(line -> line.toLowerCase(Locale.US).startsWith("sec-websocket-key:"))
                    .map(line -> line.substring(line.indexOf(':') + 1).trim())
                    .findFirst()
                    .orElseThrow(() -> new IOException("Missing Sec-WebSocket-Key"));
            String accept = Base64.getEncoder().encodeToString(
                    sha1((key + WS_GUID).getBytes(StandardCharsets.US_ASCII))
            );
            String response = "HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: " + accept + "\r\n" +
                    "\r\n";
            output = socket.getOutputStream();
            output.write(response.getBytes(StandardCharsets.US_ASCII));
            output.flush();
        }

        private Role detectRole(String header) {
            String lower = header.toLowerCase(Locale.US);
            if (lower.contains("x-remote-role: viewer")) {
                return Role.PHONE_VIEWER;
            }
            return Role.PHONE_HOST;
        }

        private void readLoop() throws IOException {
            DataInputStream input = new DataInputStream(socket.getInputStream());
            while (!socket.isClosed()) {
                int first = input.readUnsignedByte();
                int second = input.readUnsignedByte();
                int opcode = first & 0x0F;
                long length = second & 0x7FL;
                if (length == 126) {
                    length = input.readUnsignedShort();
                } else if (length == 127) {
                    length = input.readLong();
                }
                if (length > Integer.MAX_VALUE) {
                    throw new IOException("Frame too large");
                }
                boolean masked = (second & 0x80) != 0;
                byte[] mask = null;
                if (masked) {
                    mask = new byte[4];
                    input.readFully(mask);
                }
                byte[] payload = new byte[(int) length];
                input.readFully(payload);
                if (mask != null) {
                    for (int i = 0; i < payload.length; i++) {
                        payload[i] = (byte) (payload[i] ^ mask[i % 4]);
                    }
                }
                switch (opcode) {
                    case 0x1 -> onTextFrame.accept(new String(payload, StandardCharsets.UTF_8));
                    case 0x2 -> {
                        if (role == Role.PHONE_HOST) {
                            onBinaryFrame.accept(payload);
                        }
                    }
                    case 0x8 -> {
                        return;
                    }
                    case 0x9 -> sendFrame(0xA, payload);
                    default -> {
                    }
                }
            }
        }

        private void sendText(String text) {
            sendFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
        }

        private void sendBinary(byte[] bytes) {
            sendFrame(0x2, bytes);
        }

        private synchronized void sendFrame(int opcode, byte[] payload) {
            try {
                if (output == null) {
                    return;
                }
                output.write(0x80 | opcode);
                if (payload.length < 126) {
                    output.write(payload.length);
                } else if (payload.length <= 65535) {
                    output.write(126);
                    output.write(ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort((short) payload.length).array());
                } else {
                    output.write(127);
                    output.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(payload.length).array());
                }
                output.write(payload);
                output.flush();
            } catch (IOException ignored) {
                close();
            }
        }

        @Override
        public void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private enum Role {
        PHONE_HOST,
        PHONE_VIEWER
    }

    private static String readHttpHeader(DataInputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int state = 0;
        while (output.size() <= 8192) {
            int value = input.read();
            if (value < 0) {
                break;
            }
            output.write(value);
            state = switch (state) {
                case 0 -> value == '\r' ? 1 : 0;
                case 1 -> value == '\n' ? 2 : 0;
                case 2 -> value == '\r' ? 3 : 0;
                case 3 -> value == '\n' ? 4 : 0;
                default -> state;
            };
            if (state == 4) {
                break;
            }
        }
        return output.toString(StandardCharsets.US_ASCII);
    }

    private static byte[] sha1(byte[] bytes) throws IOException {
        try {
            return MessageDigest.getInstance("SHA-1").digest(bytes);
        } catch (Exception e) {
            throw new IOException(e);
        }
    }
}
