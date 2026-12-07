package com.utcbase64.remotemirror;

import java.awt.Dimension;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.util.Locale;

public final class PcInputController {
    private final Robot robot;
    private final Dimension screen;

    public PcInputController() {
        try {
            robot = new Robot();
            robot.setAutoDelay(2);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot initialize PC input controller", e);
        }
        screen = Toolkit.getDefaultToolkit().getScreenSize();
    }

    public void handle(String command) {
        String[] parts = command.trim().split("\\s+");
        if (parts.length == 0) {
            return;
        }
        String type = parts[0].toUpperCase(Locale.US);
        try {
            switch (type) {
                case "TAP" -> {
                    if (parts.length >= 3) {
                        tap(parse(parts[1]), parse(parts[2]));
                    }
                }
                case "SWIPE" -> {
                    if (parts.length >= 6) {
                        swipe(parse(parts[1]), parse(parts[2]), parse(parts[3]), parse(parts[4]), parseDuration(parts[5]));
                    }
                }
                case "MOVE" -> {
                    if (parts.length >= 3) {
                        move(parse(parts[1]), parse(parts[2]));
                    }
                }
                default -> {
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void tap(double xRatio, double yRatio) {
        move(xRatio, yRatio);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.delay(35);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }

    private void swipe(double startX, double startY, double endX, double endY, int durationMs) {
        int steps = Math.max(8, Math.min(60, durationMs / 12));
        robot.mouseMove(toX(startX), toY(startY));
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            double x = startX + (endX - startX) * t;
            double y = startY + (endY - startY) * t;
            robot.mouseMove(toX(x), toY(y));
            robot.delay(Math.max(1, durationMs / steps));
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }

    private void move(double xRatio, double yRatio) {
        robot.mouseMove(toX(xRatio), toY(yRatio));
    }

    private int toX(double ratio) {
        return (int) Math.round(clamp(ratio) * Math.max(1, screen.width - 1));
    }

    private int toY(double ratio) {
        return (int) Math.round(clamp(ratio) * Math.max(1, screen.height - 1));
    }

    private double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private double parse(String value) {
        return clamp(Double.parseDouble(value));
    }

    private int parseDuration(String value) {
        return Math.max(50, Math.min(1200, Integer.parseInt(value)));
    }
}
