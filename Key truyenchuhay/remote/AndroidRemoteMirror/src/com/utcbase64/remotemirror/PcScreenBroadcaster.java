package com.utcbase64.remotemirror;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.function.Consumer;

public final class PcScreenBroadcaster implements AutoCloseable {
    private final Consumer<byte[]> frameSender;
    private volatile boolean running;
    private Thread thread;

    public PcScreenBroadcaster(Consumer<byte[]> frameSender) {
        this.frameSender = frameSender;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this::loop, "pc-screen-broadcaster");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    private void loop() {
        try {
            Robot robot = new Robot();
            Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
            Rectangle captureRect = new Rectangle(0, 0, screen.width, screen.height);
            long interval = 1000L / 12L;
            while (running) {
                long started = System.currentTimeMillis();
                BufferedImage capture = robot.createScreenCapture(captureRect);
                BufferedImage scaled = scale(capture, 1280);
                frameSender.accept(encodeJpeg(scaled, 0.55f));
                capture.flush();
                scaled.flush();
                long elapsed = System.currentTimeMillis() - started;
                if (elapsed < interval) {
                    Thread.sleep(interval - elapsed);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private BufferedImage scale(BufferedImage source, int maxLongSide) {
        int sourceLong = Math.max(source.getWidth(), source.getHeight());
        if (sourceLong <= maxLongSide) {
            return source;
        }
        double scale = maxLongSide / (double) sourceLong;
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        graphics.drawImage(source.getScaledInstance(width, height, Image.SCALE_FAST), 0, 0, null);
        graphics.dispose();
        return output;
    }

    private byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            throw new IOException("No JPEG writer");
        }
        ImageWriter writer = writers.next();
        ImageWriteParam params = writer.getDefaultWriteParam();
        params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        params.setCompressionQuality(quality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256 * 1024);
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    @Override
    public void close() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }
}
