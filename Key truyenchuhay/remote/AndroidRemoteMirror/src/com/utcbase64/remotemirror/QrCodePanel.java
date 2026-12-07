package com.utcbase64.remotemirror;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

public final class QrCodePanel extends JPanel {
    private BufferedImage qrImage;

    public QrCodePanel() {
        setPreferredSize(new Dimension(260, 260));
        setOpaque(false);
    }

    public void setText(String text) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 204, 204);
            BufferedImage image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? Color.BLACK.getRGB() : Color.WHITE.getRGB());
                }
            }
            qrImage = image;
        } catch (WriterException e) {
            qrImage = null;
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int cardSize = Math.min(getWidth(), getHeight()) - 8;
        int cardX = (getWidth() - cardSize) / 2;
        int cardY = (getHeight() - cardSize) / 2;
        g2.setColor(Color.WHITE);
        g2.fillRoundRect(cardX, cardY, cardSize, cardSize, 30, 30);
        g2.setColor(new Color(0, 86, 170));
        g2.setStroke(new BasicStroke(3f));
        g2.drawRoundRect(cardX, cardY, cardSize, cardSize, 30, 30);
        if (qrImage != null) {
            int x = (getWidth() - qrImage.getWidth()) / 2;
            int y = (getHeight() - qrImage.getHeight()) / 2;
            g2.drawImage(qrImage, x, y, null);
        }
        g2.dispose();
    }
}
