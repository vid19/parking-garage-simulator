package io.github.vid19.garage.gui;

import java.awt.Color;
import java.awt.Font;

/** Shared colors and fonts so the server and client windows look like one product. */
public final class Palette {

    public static final Color ASPHALT = new Color(0x3B3F45);
    public static final Color ASPHALT_EDGE = new Color(0x2B2E33);
    public static final Color LINE = new Color(0xE8E8E8);
    public static final Color FREE = new Color(0x4CAF50);
    public static final Color OCCUPIED = new Color(0x607D8B);
    public static final Color RESERVED = new Color(0xFFB300);
    public static final Color SELECTED = new Color(0x2196F3);
    public static final Color SURGE = new Color(0xE53935);
    public static final Color INK = new Color(0x212121);
    public static final Color QUIET = new Color(0x757575);
    public static final Color PANEL = new Color(0xF5F6F8);

    /** Car body colors; each plate maps to one so a car keeps its color while parked. */
    private static final Color[] CAR_COLORS = {
        new Color(0xD32F2F), new Color(0x1976D2), new Color(0x388E3C), new Color(0xF5F5F5),
        new Color(0x212121), new Color(0x7B1FA2), new Color(0x6D4C41), new Color(0x90A4AE),
        new Color(0x00838F), new Color(0xC2185B)
    };

    public static final Font TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 15);
    public static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font BODY_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font SMALL = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    public static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private Palette() {
    }

    public static Color carColor(String plate) {
        return CAR_COLORS[Math.floorMod(plate == null ? 0 : plate.hashCode(), CAR_COLORS.length)];
    }

    public static String dollars(long cents) {
        return "$%,.2f".formatted(cents / 100.0);
    }
}
