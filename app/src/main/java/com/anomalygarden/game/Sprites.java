package com.anomalygarden.game;

import android.graphics.Bitmap;

/** Процедурная пиксельная графика: тайлы, иконки и аномальные растения. */
final class Sprites {
    static final int INK = 0xFF0B0F1A;
    static final int SHADOW = 0xFF121A2E;
    static final int PANEL = 0xFF1B2542;
    static final int PANEL2 = 0xFF2A3866;
    static final int GOLD = 0xFFFFC857;
    static final int TEXT = 0xFFE8F0FF;
    static final int MUTED = 0xFF93A6D0;
    static final int RED = 0xFFFF5B7F;
    static final int GREEN = 0xFF6BE585;
    static final int CYAN = 0xFF6EE7F9;
    static final int PURPLE = 0xFFB48CFF;
    static final int CREAM = 0xFFFFE7B0;
    static final int BROWN = 0xFF8A5A3B;
    static final int PINK = 0xFFFF8FD0;
    static final int BONE = 0xFFF2F4F8;
    static final int SOIL = 0xFF5A3527;

    static final Bitmap[] tiles = new Bitmap[6];
    static Bitmap seedIcon, waterIcon, lockIcon, starIcon, sparkIcon;
    static final Bitmap[] gems = new Bitmap[4];

    private static final int[][] PLANT_PALS = {
            {GREEN, CYAN}, {PURPLE, PINK}, {RED, GOLD}, {CYAN, GREEN},
            {PURPLE, CYAN}, {GOLD, RED}, {PINK, PURPLE}, {GREEN, GOLD}
    };
    private static final String[] PAL_NAMES = {
            "Лучистый", "Тёмный", "Ядовитый", "Ледяной",
            "Радиоактивный", "Сумрачный", "Плазменный", "Инфернальный"
    };
    private static final String[] BODY_NAMES = {"Гриб", "Кактус", "Цветок", "Глаз"};
    private static final String[] MUT_NAMES = {"-мутант", "-ужас", "-призрак", "-гибрид"};
    private static final String[] RARITY_NAMES = {
            "Обычный", "Редкий", "Эпический", "Легендарный"
    };
    private static final int[] RARITY_COLORS = {MUTED, GREEN, CYAN, GOLD};

    private Sprites() {}

    static void init() {
        for (int i = 0; i < tiles.length; i++) tiles[i] = tile(i);

        Px p = new Px(16, 16);
        p.disc(8, 10, 6, INK);
        p.disc(8, 10, 5, BROWN);
        p.disc(8, 9, 4, CREAM);
        p.set(6, 8, 0xFFFFFFFF);
        p.rect(8, 3, 1, 3, GREEN);
        p.set(7, 4, GREEN);
        p.set(10, 4, GREEN);
        seedIcon = p.bitmap();

        p = new Px(16, 16);
        p.disc(8, 9, 7, INK);
        p.disc(8, 9, 6, PANEL2);
        p.tri(8, 2, 4, 10, 12, 10, CYAN);
        p.set(6, 8, TEXT);
        p.set(6, 9, TEXT);
        waterIcon = p.bitmap();

        p = new Px(16, 16);
        p.rect(4, 6, 8, 8, INK);
        p.rect(5, 7, 6, 6, PANEL2);
        p.line(8, 7, 8, 12, GOLD);
        p.disc(8, 5, 3, INK);
        p.disc(8, 5, 2, GOLD);
        lockIcon = p.bitmap();

        p = new Px(16, 16);
        p.tri(8, 1, 3, 8, 5, 14, INK);
        p.tri(8, 3, 5, 8, 6, 12, GOLD);
        p.tri(8, 3, 8, 8, 8, 12, CREAM);
        starIcon = p.bitmap();

        p = new Px(16, 16);
        p.disc(8, 8, 6, INK);
        p.disc(8, 8, 4, PURPLE);
        p.line(8, 1, 8, 15, TEXT);
        p.line(1, 8, 15, 8, TEXT);
        sparkIcon = p.bitmap();

        for (int r = 0; r < 4; r++) {
            p = new Px(16, 16);
            int col = RARITY_COLORS[r];
            p.tri(8, 1, 2, 7, 8, 14, INK);
            p.tri(8, 1, 14, 7, 8, 14, INK);
            p.tri(8, 3, 4, 7, 8, 12, col);
            p.tri(8, 3, 12, 7, 8, 12, col);
            p.line(8, 3, 8, 12, 0x66FFFFFF);
            if (r == 3) { p.set(4, 5, TEXT); p.set(12, 5, TEXT); }
            gems[r] = p.bitmap();
        }
    }

    /** Маленький холст с побайтовым доступом к пикселям. */
    static final class Px {
        final int w, h;
        final int[] data;

        Px(int w, int h) {
            this.w = w;
            this.h = h;
            this.data = new int[w * h];
        }

        void set(int x, int y, int c) {
            if (x >= 0 && y >= 0 && x < w && y < h) data[y * w + x] = c;
        }

        void rect(int x, int y, int rw, int rh, int c) {
            for (int j = y; j < y + rh; j++) for (int i = x; i < x + rw; i++) set(i, j, c);
        }

        void frame(int x, int y, int rw, int rh, int c) {
            rect(x, y, rw, 1, c);
            rect(x, y + rh - 1, rw, 1, c);
            rect(x, y, 1, rh, c);
            rect(x + rw - 1, y, 1, rh, c);
        }

        void disc(int cx, int cy, int r, int c) {
            for (int j = -r; j <= r; j++)
                for (int i = -r; i <= r; i++)
                    if (i * i + j * j <= r * r) set(cx + i, cy + j, c);
        }

        void line(int x0, int y0, int x1, int y1, int c) {
            int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
            int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
            int err = dx - dy;
            while (true) {
                set(x0, y0, c);
                if (x0 == x1 && y0 == y1) break;
                int e2 = 2 * err;
                if (e2 > -dy) { err -= dy; x0 += sx; }
                if (e2 < dx) { err += dx; y0 += sy; }
            }
        }

        void tri(int x0, int y0, int x1, int y1, int x2, int y2, int c) {
            int minx = Math.min(x0, Math.min(x1, x2));
            int maxx = Math.max(x0, Math.max(x1, x2));
            int miny = Math.min(y0, Math.min(y1, y2));
            int maxy = Math.max(y0, Math.max(y1, y2));
            for (int y = miny; y <= maxy; y++) {
                for (int x = minx; x <= maxx; x++) {
                    int d1 = sign(x, y, x0, y0, x1, y1);
                    int d2 = sign(x, y, x1, y1, x2, y2);
                    int d3 = sign(x, y, x2, y2, x0, y0);
                    boolean neg = (d1 < 0) || (d2 < 0) || (d3 < 0);
                    boolean pos = (d1 > 0) || (d2 > 0) || (d3 > 0);
                    if (!(neg && pos)) set(x, y, c);
                }
            }
        }

        private int sign(int x1, int y1, int x2, int y2, int x3, int y3) {
            return (x1 - x3) * (y2 - y3) - (x2 - x3) * (y1 - y3);
        }

        Bitmap bitmap() {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            b.setPixels(data, 0, w, 0, 0, w, h);
            return b;
        }
    }

    private static Bitmap tile(int t) {
        Px p = new Px(16, 16);
        // общий «стеклянный» блик
        p.rect(2, 2, 3, 1, 0x66FFFFFF);
        switch (t) {
            case 0: { // Глаз
                p.frame(1, 2, 14, 12, INK);
                p.rect(2, 3, 12, 10, PURPLE);
                p.rect(2, 3, 12, 1, 0xFFD6B8FF);
                p.disc(8, 8, 6, INK);
                p.disc(8, 8, 5, TEXT);
                p.disc(8, 8, 4, CYAN);
                p.disc(8, 8, 2, PANEL2);
                p.disc(8, 8, 1, INK);
                p.set(10, 6, TEXT);
                p.set(9, 6, TEXT);
                p.line(3, 3, 2, 1, INK);
                p.line(8, 2, 8, 0, INK);
                p.line(13, 3, 14, 1, INK);
                break;
            }
            case 1: { // Гриб
                p.rect(2, 5, 12, 7, INK);
                p.rect(3, 5, 10, 6, RED);
                p.rect(3, 5, 10, 1, PINK);
                p.rect(5, 2, 6, 5, INK);
                p.rect(5, 3, 6, 4, RED);
                p.set(6, 3, PINK);
                p.disc(5, 7, 1, CREAM);
                p.disc(11, 7, 1, CREAM);
                p.set(8, 5, CREAM);
                p.rect(6, 11, 4, 4, INK);
                p.rect(7, 11, 3, 4, CREAM);
                p.set(7, 13, INK);
                p.set(9, 13, INK);
                break;
            }
            case 2: { // Кактус
                p.rect(5, 2, 6, 13, INK);
                p.rect(6, 3, 4, 12, GREEN);
                p.rect(6, 3, 1, 12, 0xFFB6FFC8);
                p.rect(2, 7, 4, 6, INK);
                p.rect(3, 8, 2, 5, GREEN);
                p.rect(10, 6, 4, 6, INK);
                p.rect(11, 7, 2, 5, GREEN);
                p.set(6, 5, GOLD); p.set(9, 6, GOLD);
                p.set(6, 9, GOLD); p.set(9, 11, GOLD);
                p.set(3, 10, GOLD); p.set(12, 9, GOLD);
                p.disc(8, 2, 3, INK);
                p.disc(8, 2, 2, PINK);
                p.set(8, 1, CREAM);
                break;
            }
            case 3: { // Семя
                p.disc(8, 10, 6, INK);
                p.disc(8, 10, 5, BROWN);
                p.disc(8, 9, 4, CREAM);
                p.set(6, 8, 0xFFFFFFFF);
                p.line(7, 7, 9, 10, BROWN);
                p.rect(8, 2, 1, 4, GREEN);
                p.set(7, 3, GREEN);
                p.set(10, 3, GREEN);
                p.set(8, 13, GOLD);
                break;
            }
            case 4: { // Череп
                p.disc(8, 7, 6, INK);
                p.disc(8, 7, 5, BONE);
                p.rect(5, 11, 6, 4, INK);
                p.rect(6, 11, 4, 3, BONE);
                p.rect(5, 6, 3, 3, INK);
                p.rect(8, 6, 3, 3, INK);
                p.set(5, 6, RED); p.set(10, 6, RED);
                p.set(7, 10, INK); p.set(9, 10, INK);
                p.line(7, 12, 7, 14, INK);
                p.line(9, 12, 9, 14, INK);
                break;
            }
            default: { // Цветок
                p.line(8, 15, 8, 9, GREEN);
                p.set(6, 12, GREEN);
                p.set(10, 11, GREEN);
                p.disc(8, 3, 3, INK);
                p.disc(8, 3, 2, PURPLE);
                p.disc(11, 5, 3, INK);
                p.disc(11, 5, 2, CYAN);
                p.disc(11, 8, 3, INK);
                p.disc(11, 8, 2, PURPLE);
                p.disc(5, 5, 3, INK);
                p.disc(5, 5, 2, CYAN);
                p.disc(5, 8, 3, INK);
                p.disc(5, 8, 2, PURPLE);
                p.disc(8, 6, 3, INK);
                p.disc(8, 6, 2, GOLD);
                p.set(7, 5, CREAM);
                break;
            }
        }
        return p.bitmap();
    }

    static int rarityOf(int code) { return (code >> 13) & 3; }

    static int rarityColor(int rarity) { return RARITY_COLORS[rarity & 3]; }

    static String rarityName(int rarity) { return RARITY_NAMES[rarity & 3]; }

    static Bitmap plant(int code) {
        int body = code & 3;
        int pal = (code >> 2) & 7;
        int eyes = (code >> 5) & 3;
        int spikes = (code >> 7) & 1;
        int glow = (code >> 8) & 1;
        int hat = (code >> 9) & 3;
        int mut = (code >> 11) & 3;
        int rarity = rarityOf(code);
        int rcol = RARITY_COLORS[rarity];

        int a = PLANT_PALS[pal][0], b = PLANT_PALS[pal][1];
        Px p = new Px(32, 32);

        // Аура редкости
        if (rarity >= 1) {
            int alpha = rarity == 3 ? 0x55 : (rarity == 2 ? 0x33 : 0x22);
            p.disc(16, 20, 14, (alpha << 24) | (rcol & 0xFFFFFF));
            if (rarity >= 2) {
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI / 4;
                    p.set(16 + (int) (14 * Math.cos(ang)), 20 + (int) (13 * Math.sin(ang)), rcol);
                }
            }
        }
        if (glow != 0) p.disc(16, 20, 11, (0x22 << 24) | (a & 0xFFFFFF));

        // Почва
        p.rect(2, 28, 28, 3, INK);
        p.rect(3, 28, 26, 2, SOIL);
        for (int x = 5; x < 29; x += 4) p.set(x, 29, x % 8 == 1 ? GOLD : BROWN);

        switch (body) {
            case 0: { // гриб
                p.rect(14, 18, 4, 10, INK);
                p.rect(15, 19, 3, 9, CREAM);
                p.disc(16, 16, 10, INK);
                p.disc(16, 16, 9, a);
                p.disc(12, 14, 2, b);
                p.disc(21, 13, 2, b);
                p.disc(16, 11, 1, CREAM);
                p.rect(9, 12, 2, 1, 0x88FFFFFF);
                break;
            }
            case 1: { // кактус
                p.rect(12, 7, 8, 21, INK);
                p.rect(13, 8, 6, 20, a);
                p.rect(13, 8, 1, 20, 0xAAFFFFFF);
                p.rect(7, 14, 5, 7, INK);
                p.rect(8, 15, 3, 5, a);
                p.rect(20, 12, 5, 8, INK);
                p.rect(21, 13, 3, 6, a);
                p.disc(16, 6, 4, INK);
                p.disc(16, 6, 3, b);
                break;
            }
            case 2: { // цветок
                p.line(16, 28, 16, 16, GREEN);
                p.set(12, 22, GREEN); p.set(20, 20, GREEN);
                p.disc(16, 7, 6, INK); p.disc(16, 7, 5, b);
                p.disc(11, 11, 5, INK); p.disc(11, 11, 4, a);
                p.disc(21, 11, 5, INK); p.disc(21, 11, 4, a);
                p.disc(11, 17, 4, INK); p.disc(11, 17, 3, b);
                p.disc(21, 17, 4, INK); p.disc(21, 17, 3, a);
                p.disc(16, 12, 6, INK); p.disc(16, 12, 5, GOLD);
                p.set(14, 10, CREAM);
                break;
            }
            default: { // глаз
                p.rect(15, 24, 3, 5, a);
                p.disc(16, 14, 12, INK);
                p.disc(16, 14, 11, TEXT);
                p.disc(16, 14, 8, b);
                p.disc(16, 14, 6, a);
                p.disc(16, 14, 3, INK);
                p.disc(18, 11, 1, TEXT);
                break;
            }
        }

        if (eyes == 1) {
            p.disc(13, 19, 3, INK); p.disc(20, 19, 3, INK);
            p.disc(13, 19, 1, TEXT); p.disc(20, 19, 1, TEXT);
        } else if (eyes == 2) {
            p.disc(12, 18, 3, INK); p.disc(16, 20, 3, INK); p.disc(20, 18, 3, INK);
            p.disc(12, 18, 1, RED); p.disc(16, 20, 1, RED); p.disc(20, 18, 1, RED);
        } else if (eyes == 3) {
            p.rect(11, 17, 11, 6, INK);
            p.rect(12, 18, 9, 4, CYAN);
            p.rect(13, 19, 2, 2, INK);
            p.rect(18, 19, 2, 2, INK);
        }

        if (spikes != 0) {
            p.line(8, 8, 4, 3, GOLD);
            p.line(24, 9, 28, 4, GOLD);
            p.line(7, 22, 2, 24, GOLD);
            p.line(25, 21, 30, 23, GOLD);
        }

        switch (hat) {
            case 1:
                p.tri(11, 6, 21, 6, 16, 0, INK);
                p.tri(12, 5, 20, 5, 16, 2, GOLD);
                p.set(16, 2, TEXT);
                break;
            case 2:
                p.line(16, 6, 13, 1, PURPLE);
                p.line(16, 6, 20, 0, PURPLE);
                p.disc(13, 1, 2, INK); p.disc(13, 1, 1, PINK);
                p.disc(20, 0, 2, INK); p.disc(20, 0, 1, CYAN);
                break;
            case 3:
                p.rect(10, 3, 13, 3, INK);
                p.rect(11, 3, 11, 1, GOLD);
                p.set(12, 2, TEXT); p.set(16, 2, TEXT); p.set(20, 2, TEXT);
                break;
            default:
                break;
        }

        if (mut == 1) { p.disc(4, 13, 3, INK); p.disc(4, 13, 2, PURPLE);
                        p.disc(28, 16, 3, INK); p.disc(28, 16, 2, CYAN); }
        if (mut == 2) { p.line(4, 26, 2, 30, PINK); p.line(28, 25, 30, 29, PINK); }
        if (mut == 3) { p.set(6, 5, CYAN); p.set(26, 4, PINK); p.set(3, 18, GOLD); }

        if (rarity == 3) {
            p.set(2, 3, TEXT); p.set(29, 4, GOLD);
            p.set(4, 1, GOLD); p.set(27, 2, TEXT);
        }

        return p.bitmap();
    }

    static String plantName(int code) {
        int pal = (code >> 2) & 7;
        int body = code & 3;
        int mut = (code >> 11) & 3;
        return PAL_NAMES[pal] + " " + BODY_NAMES[body] + MUT_NAMES[mut];
    }
}
