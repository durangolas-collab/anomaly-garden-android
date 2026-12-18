package com.anomalygarden.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Вся игра: меню, уровни, «три в ряд», огород и коллекция. */
public class GameView extends View {
    static final String VERSION = "1.0.0";
    static final int VW = 480, VH = 800;
    static final int SIZE = 7;
    static final int CELL = 52, GAP = 4, STRIDE = CELL + GAP;
    static final int BX = (VW - (SIZE * CELL + (SIZE - 1) * GAP)) / 2;
    static final int BY = 185;
    static final int MAX_LEVEL = 24;

    enum Screen { MENU, LEVELS, GAME, GARDEN, COLLECT, HELP }
    enum Phase { IDLE, SWAP, SWAPBACK, CLEAR, FALL, WIN, LOSE }

    static final class Cell {
        int type;
        float px, py;
        float scale = 1f;

        Cell(int type, float x, float y) {
            this.type = type;
            this.px = x;
            this.py = y;
        }
    }

    private final SharedPreferences prefs;
    private final Paint p;
    private final Paint tp;
    private final Random rnd = new Random();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            invalidate();
            handler.postDelayed(this, 16);
        }
    };

    private final Cell[][] cells = new Cell[SIZE][SIZE];
    private boolean[][] marked = new boolean[SIZE][SIZE];

    private Screen screen = Screen.MENU;
    private Phase phase = Phase.IDLE;
    private int seeds, unlocked, level = 1, score, moves, target;
    private int selR = -1, selC = -1;
    private int timer = 0, combo = 0;
    private int sw1r, sw1c, sw2r, sw2c;
    private int[] plots = new int[6];
    private int[] plotPlants = new int[6];
    private String collection = "";
    private int plotAnim = 0;
    private String toast = "";
    private int toastT = 0;
    private float starT = 0f;
    private final int menuPlantCode;
    private final float[] starX = new float[48];
    private final float[] starY = new float[48];

    private final RectF bPlay = new RectF(140, 330, 340, 390);
    private final RectF bGarden = new RectF(140, 410, 340, 470);
    private final RectF bCollect = new RectF(140, 490, 340, 550);
    private final RectF bHelp = new RectF(140, 570, 340, 620);
    private final RectF bBackTop = new RectF(24, 28, 132, 72);
    private final RectF bBackLow = new RectF(30, 716, 190, 766);
    private final RectF bToCollect = new RectF(290, 716, 450, 766);
    private final RectF bGameBack = new RectF(40, 620, 190, 675);
    private final RectF bGameRetry = new RectF(290, 620, 440, 675);
    private final RectF bWinNext = new RectF(80, 490, 230, 545);
    private final RectF bWinGarden = new RectF(250, 490, 400, 545);
    private final RectF bWinMenu = new RectF(80, 552, 400, 600);

    public GameView(Context ctx) {
        super(ctx);
        prefs = ctx.getSharedPreferences("anomaly_garden", Context.MODE_PRIVATE);
        Sprites.init();
        p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setFilterBitmap(false);
        tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        tp.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < starX.length; i++) {
            starX[i] = rnd.nextInt(VW);
            starY[i] = rnd.nextInt(VH);
        }
        load();
        menuPlantCode = randomCode() | (1 << 8);
        startLevel(level);
        screen = Screen.MENU;
    }

    // ----------数据存储----------

    private void load() {
        seeds = prefs.getInt("seeds", 5);
        unlocked = prefs.getInt("unlocked", 1);
        String ps = prefs.getString("plots", null);
        if (ps != null) {
            String[] parts = ps.split(",");
            for (int i = 0; i < 6 && i < parts.length; i++) {
                try { plots[i] = Integer.parseInt(parts[i]); } catch (Exception ignored) {}
            }
        }
        String pp = prefs.getString("plotPlants", null);
        if (pp != null) {
            String[] parts = pp.split(",");
            for (int i = 0; i < 6 && i < parts.length; i++) {
                try { plotPlants[i] = Integer.parseInt(parts[i]); } catch (Exception ignored) {}
            }
        }
        collection = prefs.getString("collection", "");
    }

    private void save() {
        StringBuilder ps = new StringBuilder(), pp = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) { ps.append(','); pp.append(','); }
            ps.append(plots[i]);
            pp.append(plotPlants[i]);
        }
        prefs.edit()
                .putInt("seeds", seeds)
                .putInt("unlocked", unlocked)
                .putString("plots", ps.toString())
                .putString("plotPlants", pp.toString())
                .putString("collection", collection)
                .apply();
    }

    // ----------игровой цикл----------

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.post(ticker);
    }

    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    private void tick() {
        starT += 0.016f;
        if (toastT > 0) toastT -= 16;
        if (plotAnim > 0) plotAnim -= 16;
        if (screen == Screen.GAME) updateGame();
    }

    private void updateGame() {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                Cell cell = cells[r][c];
                if (cell == null) continue;
                cell.px += (c - cell.px) * 0.35f;
                cell.py += (r - cell.py) * 0.35f;
            }
        }
        if (phase == Phase.SWAP) {
            timer -= 16;
            if (timer <= 0) {
                int n = findMatches();
                if (n > 0) {
                    moves--;
                    combo = 1;
                    phase = Phase.CLEAR;
                    timer = 200;
                } else {
                    reverseSwap();
                    phase = Phase.SWAPBACK;
                    timer = 180;
                }
            }
        } else if (phase == Phase.SWAPBACK) {
            timer -= 16;
            if (timer <= 0) phase = Phase.IDLE;
        } else if (phase == Phase.CLEAR) {
            timer -= 16;
            for (int r = 0; r < SIZE; r++) {
                for (int c = 0; c < SIZE; c++) {
                    if (marked[r][c] && cells[r][c] != null) {
                        cells[r][c].scale -= 0.075f;
                    }
                }
            }
            if (timer <= 0) {
                score += countMarked() * 10 * combo;
                for (int r = 0; r < SIZE; r++)
                    for (int c = 0; c < SIZE; c++)
                        if (marked[r][c]) cells[r][c] = null;
                applyGravity();
                phase = Phase.FALL;
                timer = 220;
            }
        } else if (phase == Phase.FALL) {
            timer -= 16;
            if (timer <= 0) {
                int n = findMatches();
                if (n > 0) {
                    combo++;
                    phase = Phase.CLEAR;
                    timer = 190;
                } else {
                    finishTurn();
                }
            }
        }
    }

    private int countMarked() {
        int n = 0;
        for (int r = 0; r < SIZE; r++)
            for (int c = 0; c < SIZE; c++)
                if (marked[r][c]) n++;
        return n;
    }

    private void finishTurn() {
        if (score >= target) {
            int reward = 2 + level;
            seeds += reward;
            if (level + 1 > unlocked) unlocked = Math.min(MAX_LEVEL, level + 1);
            save();
            toast("+" + reward + " семян! Уровень " + level + " пройден");
            phase = Phase.WIN;
        } else if (moves <= 0) {
            phase = Phase.LOSE;
        } else {
            phase = Phase.IDLE;
        }
    }

    // ----------логика поля----------

    private int targetFor(int lv) { return 650 + (lv - 1) * 280; }
    private int movesFor(int lv) { return 25 - Math.min(9, (lv - 1) / 2); }

    private void startLevel(int lv) {
        level = Math.max(1, Math.min(MAX_LEVEL, lv));
        target = targetFor(level);
        moves = movesFor(level);
        score = 0;
        combo = 0;
        selR = selC = -1;
        phase = Phase.IDLE;
        genBoard();
    }

    private boolean makesMatch(int r, int c, int t) {
        if (c >= 2 && cells[r][c - 1] != null && cells[r][c - 2] != null
                && cells[r][c - 1].type == t && cells[r][c - 2].type == t) return true;
        return r >= 2 && cells[r - 1][c] != null && cells[r - 2][c] != null
                && cells[r - 1][c].type == t && cells[r - 2][c].type == t;
    }

    private void genBoard() {
        int guard = 0;
        do {
            for (int r = 0; r < SIZE; r++) {
                for (int c = 0; c < SIZE; c++) {
                    int t;
                    int attempts = 0;
                    do {
                        t = rnd.nextInt(6);
                        attempts++;
                    } while (attempts < 40 && makesMatch(r, c, t));
                    cells[r][c] = new Cell(t, c, r);
                }
            }
            guard++;
        } while (!hasMove() && guard < 40);
    }

    private boolean hasMove() {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (c + 1 < SIZE) {
                    swapRefs(r, c, r, c + 1);
                    boolean ok = findMatches() > 0;
                    swapRefs(r, c, r, c + 1);
                    if (ok) return true;
                }
                if (r + 1 < SIZE) {
                    swapRefs(r, c, r + 1, c);
                    boolean ok = findMatches() > 0;
                    swapRefs(r, c, r + 1, c);
                    if (ok) return true;
                }
            }
        }
        return false;
    }

    private void swapRefs(int r1, int c1, int r2, int c2) {
        Cell tmp = cells[r1][c1];
        cells[r1][c1] = cells[r2][c2];
        cells[r2][c2] = tmp;
    }

    private int findMatches() {
        marked = new boolean[SIZE][SIZE];
        for (int r = 0; r < SIZE; r++) {
            int c = 0;
            while (c < SIZE) {
                Cell a = cells[r][c];
                int t = a == null ? -1 : a.type;
                int e = c + 1;
                while (e < SIZE && t >= 0 && cells[r][e] != null && cells[r][e].type == t) e++;
                if (t >= 0 && e - c >= 3) for (int i = c; i < e; i++) marked[r][i] = true;
                c = e;
            }
        }
        for (int c = 0; c < SIZE; c++) {
            int r = 0;
            while (r < SIZE) {
                Cell a = cells[r][c];
                int t = a == null ? -1 : a.type;
                int e = r + 1;
                while (e < SIZE && t >= 0 && cells[e][c] != null && cells[e][c].type == t) e++;
                if (t >= 0 && e - r >= 3) for (int i = r; i < e; i++) marked[i][c] = true;
                r = e;
            }
        }
        return countMarked();
    }

    private void applyGravity() {
        for (int c = 0; c < SIZE; c++) {
            int write = SIZE - 1;
            for (int r = SIZE - 1; r >= 0; r--) {
                if (cells[r][c] != null) {
                    cells[write][c] = cells[r][c];
                    write--;
                }
            }
            for (int r = write; r >= 0; r--) {
                Cell nc = new Cell(rnd.nextInt(6), c, r - write - 1);
                cells[r][c] = nc;
            }
        }
    }

    private void beginSwap(int r1, int c1, int r2, int c2) {
        sw1r = r1; sw1c = c1; sw2r = r2; sw2c = c2;
        Cell a = cells[r1][c1], b = cells[r2][c2];
        cells[r1][c1] = b;
        cells[r2][c2] = a;
        a.px = c1; a.py = r1;
        b.px = c2; b.py = r2;
        selR = selC = -1;
        phase = Phase.SWAP;
        timer = 180;
    }

    private void reverseSwap() {
        Cell a = cells[sw2r][sw2c], b = cells[sw1r][sw1c];
        cells[sw1r][sw1c] = a;
        cells[sw2r][sw2c] = b;
        a.px = sw2c; a.py = sw2r;
        b.px = sw1c; b.py = sw1r;
    }

    // ----------огород----------

    private int randomCode() { return rnd.nextInt(1 << 13); }

    private void tapPlot(int i) {
        if (plotAnim > 0) return;
        int st = plots[i];
        if (st == 0) {
            if (seeds <= 0) { say("Нет семян! Проходи уровни"); return; }
            seeds--;
            plots[i] = 1;
            plotPlants[i] = randomCode();
            say("Семя посажено");
        } else if (st < 4) {
            plots[i] = st + 1;
            say(plots[i] == 4 ? "Растение созрело!" : "Полито! Ещё " + (4 - plots[i]));
        } else {
            int code = plotPlants[i];
            if (!collection.isEmpty()) collection += ",";
            collection += code;
            plots[i] = 0;
            seeds++;
            say("Собрано: " + Sprites.plantName(code));
        }
        plotAnim = 220;
        save();
    }

    private int[] collectionCodes() {
        if (collection.isEmpty()) return new int[0];
        String[] parts = collection.split(",");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { out[i] = Integer.parseInt(parts[i]); } catch (Exception ignored) {}
        }
        return out;
    }

    private void say(String s) { toast = s; toastT = 1800; }

    // ----------ввод----------

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float s = Math.min(getWidth() / (float) VW, getHeight() / (float) VH);
        float ox = (getWidth() - VW * s) / 2f;
        float oy = (getHeight() - VH * s) / 2f;
        float x = (e.getX() - ox) / s;
        float y = (e.getY() - oy) / s;

        switch (screen) {
            case MENU:
                if (bPlay.contains(x, y)) { screen = Screen.LEVELS; }
                else if (bGarden.contains(x, y)) { screen = Screen.GARDEN; }
                else if (bCollect.contains(x, y)) { screen = Screen.COLLECT; }
                else if (bHelp.contains(x, y)) { screen = Screen.HELP; }
                break;
            case LEVELS:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                for (int i = 0; i < MAX_LEVEL; i++) {
                    RectF r = levelRect(i);
                    if (r.contains(x, y)) {
                        if (i + 1 <= unlocked) { startLevel(i + 1); screen = Screen.GAME; }
                        else say("Уровень пока закрыт");
                        break;
                    }
                }
                break;
            case GAME:
                touchGame(x, y);
                break;
            case GARDEN:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                if (bToCollect.contains(x, y)) { screen = Screen.COLLECT; break; }
                for (int i = 0; i < 6; i++) {
                    if (plotRect(i).contains(x, y)) { tapPlot(i); break; }
                }
                break;
            case COLLECT:
            case HELP:
                if (bBackTop.contains(x, y)) screen = Screen.MENU;
                break;
        }
        invalidate();
        return true;
    }

    private void touchGame(float x, float y) {
        if (phase == Phase.WIN) {
            if (bWinNext.contains(x, y)) {
                if (level < MAX_LEVEL) startLevel(level + 1);
                else { screen = Screen.LEVELS; }
            } else if (bWinGarden.contains(x, y)) screen = Screen.GARDEN;
            else if (bWinMenu.contains(x, y)) screen = Screen.MENU;
            return;
        }
        if (phase == Phase.LOSE) {
            if (bGameRetry.contains(x, y)) startLevel(level);
            else if (bGameBack.contains(x, y)) screen = Screen.MENU;
            return;
        }
        if (phase != Phase.IDLE) return;
        if (bGameBack.contains(x, y)) { screen = Screen.MENU; return; }
        if (bGameRetry.contains(x, y)) { startLevel(level); return; }
        if (x < BX || y < BY || x >= BX + SIZE * STRIDE || y >= BY + SIZE * STRIDE) return;
        int c = (int) ((x - BX) / STRIDE);
        int r = (int) ((y - BY) / STRIDE);
        if (r < 0 || c < 0 || r >= SIZE || c >= SIZE) return;
        if (selR < 0) {
            selR = r; selC = c;
        } else if (selR == r && selC == c) {
            selR = selC = -1;
        } else if (Math.abs(selR - r) + Math.abs(selC - c) == 1) {
            beginSwap(selR, selC, r, c);
        } else {
            selR = r; selC = c;
        }
    }

    // ----------отрисовка----------

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float s = Math.min(getWidth() / (float) VW, getHeight() / (float) VH);
        float ox = (getWidth() - VW * s) / 2f;
        float oy = (getHeight() - VH * s) / 2f;
        c.save();
        c.translate(ox, oy);
        c.scale(s, s);
        drawBg(c);
        switch (screen) {
            case MENU: drawMenu(c); break;
            case LEVELS: drawLevels(c); break;
            case GAME: drawGame(c); break;
            case GARDEN: drawGarden(c); break;
            case COLLECT: drawCollect(c); break;
            case HELP: drawHelp(c); break;
        }
        if (toastT > 0) drawToast(c);
        c.restore();
    }

    private void drawBg(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.INK);
        c.drawRect(0, 0, VW, VH, p);
        for (int i = 0; i < starX.length; i++) {
            float a = 90 + 165 * (0.5f + 0.5f * (float) Math.sin(starT * 1.7f + i));
            p.setColor((((int) a) << 24) | 0xB9D4FF);
            float yy = (starY[i] + starT * (3 + i % 4)) % VH;
            c.drawRect(starX[i], yy, starX[i] + 2, yy + 2, p);
        }
        p.setColor(0x181B3A);
        c.drawRect(0, VH - 26, VW, VH, p);
    }

    private void text(Canvas c, String s, float x, float y, float size, int col, Paint.Align al) {
        tp.setTextSize(size);
        tp.setTextAlign(al);
        tp.setColor(Sprites.INK);
        c.drawText(s, x + 2, y + 2, tp);
        tp.setColor(col);
        c.drawText(s, x, y, tp);
    }

    private void button(Canvas c, RectF r, String label, boolean on, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(on ? col : Sprites.PANEL);
        c.drawRoundRect(r, 10, 10, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(on ? Sprites.TEXT : Sprites.PANEL2);
        c.drawRoundRect(r, 10, 10, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
        text(c, label, r.centerX(), r.centerY() + 7, 20, on ? Sprites.INK : Sprites.TEXT, Paint.Align.CENTER);
    }

    private void panel(Canvas c, RectF r) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.PANEL);
        c.drawRoundRect(r, 12, 12, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(Sprites.PANEL2);
        c.drawRoundRect(r, 12, 12, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
    }

    private void drawMenu(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.PURPLE);
        c.drawRect(0, 0, VW, 8, p);
        text(c, "АНОМАЛЬНЫЙ САД", VW / 2f, 160, 38, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "версия " + VERSION, VW / 2f, 200, 19, Sprites.GOLD, Paint.Align.CENTER);
        c.drawBitmap(Sprites.plant(menuPlantCode), null,
                new RectF(196, 218, 284, 306), p);

        panel(c, new RectF(60, 296, 420, 322));
        text(c, "Семян: " + seeds + "   Уровней открыто: " + unlocked,
                VW / 2f, 316, 17, Sprites.GREEN, Paint.Align.CENTER);

        button(c, bPlay, "ИГРАТЬ", true, Sprites.GOLD);
        button(c, bGarden, "ОГОРОД", false, Sprites.GOLD);
        button(c, bCollect, "КОЛЛЕКЦИЯ", false, Sprites.GOLD);
        button(c, bHelp, "КАК ИГРАТЬ", false, Sprites.GOLD);
        text(c, "Пиксельный три-в-ряд • v" + VERSION, VW / 2f, 660, 15,
                Sprites.MUTED, Paint.Align.CENTER);
    }

    private RectF levelRect(int i) {
        int col = i % 4, row = i / 4;
        float x = 54 + col * 96, y = 150 + row * 96;
        return new RectF(x, y, x + 84, y + 84);
    }

    private void drawLevels(Canvas c) {
        text(c, "ВЫБОР УРОВНЯ", VW / 2f, 100, 30, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "Семян: " + seeds, VW / 2f, 132, 17, Sprites.GREEN, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
        for (int i = 0; i < MAX_LEVEL; i++) {
            RectF r = levelRect(i);
            boolean open = i + 1 <= unlocked;
            button(c, r, String.valueOf(i + 1), open, Sprites.GOLD);
            if (!open) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x990B0F1A);
                c.drawRoundRect(r, 10, 10, p);
                text(c, "*", r.centerX(), r.centerY() + 8, 22,
                        Sprites.MUTED, Paint.Align.CENTER);
            }
        }
        text(c, "За прохождение — семена для огорода", VW / 2f, 750, 15,
                Sprites.MUTED, Paint.Align.CENTER);
    }

    private void drawGame(Canvas c) {
        text(c, "УРОВЕНЬ " + level, VW / 2f, 46, 28, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "ходов: " + moves, 30, 82, 19, moves <= 5 ? Sprites.RED : Sprites.GOLD, Paint.Align.LEFT);
        text(c, "очки " + score + "/" + target, 450, 82, 19, Sprites.TEXT, Paint.Align.RIGHT);
        RectF bar = new RectF(30, 98, 450, 116);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.PANEL);
        c.drawRect(bar, p);
        p.setColor(Sprites.GREEN);
        c.drawRect(30, 98, 30 + 420 * Math.min(1f, (float) score / target), 116, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(Sprites.PANEL2);
        c.drawRect(bar, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);

        panel(c, new RectF(BX - 8, BY - 8, BX + SIZE * STRIDE - GAP + 8,
                BY + SIZE * STRIDE - GAP + 8));
        for (int r = 0; r < SIZE; r++) {
            for (int col = 0; col < SIZE; col++) {
                Cell cell = cells[r][col];
                if (cell == null) continue;
                float x = BX + cell.px * STRIDE;
                float y = BY + cell.py * STRIDE;
                p.setStyle(Paint.Style.FILL);
                p.setColor(((r + col) % 2 == 0) ? Sprites.SHADOW : Sprites.PANEL);
                c.drawRect(x, y, x + CELL, y + CELL, p);
                if (cell.scale > 0.02f) {
                    float sz = CELL * cell.scale;
                    float off = (CELL - sz) / 2f;
                    c.drawBitmap(Sprites.tiles[cell.type], null,
                            new RectF(x + off, y + off, x + off + sz, y + off + sz), p);
                }
            }
        }
        if (selR >= 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(Sprites.GOLD);
            c.drawRect(BX + selC * STRIDE, BY + selR * STRIDE,
                    BX + selC * STRIDE + CELL, BY + selR * STRIDE + CELL, p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(1);
        }

        button(c, bGameBack, "МЕНЮ", false, Sprites.GOLD);
        button(c, bGameRetry, "ЗАНОВО", false, Sprites.GOLD);
        text(c, "Меняй соседние пиксели местами", VW / 2f, 704, 15,
                Sprites.MUTED, Paint.Align.CENTER);
        text(c, "v" + VERSION, VW / 2f, 790, 14, Sprites.MUTED, Paint.Align.CENTER);

        if (phase == Phase.WIN) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC0B0F1A);
            c.drawRect(0, 0, VW, VH, p);
            panel(c, new RectF(50, 200, 430, 620));
            text(c, "УРОВЕНЬ ПРОЙДЕН!", VW / 2f, 270, 28, Sprites.GREEN, Paint.Align.CENTER);
            text(c, "Очки: " + score, VW / 2f, 320, 21, Sprites.TEXT, Paint.Align.CENTER);
            text(c, "+" + (2 + level) + " семян в огород", VW / 2f, 360, 21,
                    Sprites.GOLD, Paint.Align.CENTER);
            button(c, bWinNext, "ДАЛЬШЕ", true, Sprites.GOLD);
            button(c, bWinGarden, "ОГОРОД", false, Sprites.GOLD);
            button(c, bWinMenu, "В МЕНЮ", false, Sprites.GOLD);
        } else if (phase == Phase.LOSE) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC0B0F1A);
            c.drawRect(0, 0, VW, VH, p);
            panel(c, new RectF(50, 230, 430, 600));
            text(c, "ХОДОВ НЕ ОСТАЛОСЬ", VW / 2f, 300, 27, Sprites.RED, Paint.Align.CENTER);
            text(c, "Счёт: " + score + " из " + target, VW / 2f, 350, 20,
                    Sprites.TEXT, Paint.Align.CENTER);
            button(c, bGameRetry, "ЕЩЁ РАЗ", true, Sprites.GOLD);
            button(c, bGameBack, "В МЕНЮ", false, Sprites.GOLD);
        }
    }

    private RectF plotRect(int i) {
        int col = i % 3, row = i / 3;
        float x = 30 + col * 145, y = 180 + row * 200;
        return new RectF(x, y, x + 130, y + 170);
    }

    private void drawGarden(Canvas c) {
        text(c, "ОГОРОД", VW / 2f, 70, 30, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "Семена: " + seeds + "  •  Растений: " + collectionCodes().length,
                VW / 2f, 104, 17, Sprites.GREEN, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
        for (int i = 0; i < 6; i++) {
            RectF r = plotRect(i);
            int st = plots[i];
            p.setStyle(Paint.Style.FILL);
            p.setColor(Sprites.PANEL);
            c.drawRoundRect(r, 8, 8, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2);
            p.setColor(st == 4 ? Sprites.GOLD : Sprites.PANEL2);
            c.drawRoundRect(r, 8, 8, p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(1);
            p.setColor(BROWN());
            c.drawRect(r.left + 8, r.bottom - 42, r.right - 8, r.bottom - 8, p);
            if (st == 0) {
                text(c, "+", r.centerX(), r.centerY() + 10, 44, Sprites.MUTED, Paint.Align.CENTER);
                text(c, "посадить (1)", r.centerX(), r.top + 26, 14,
                        Sprites.MUTED, Paint.Align.CENTER);
            } else if (st == 1) {
                c.drawBitmap(Sprites.seedIcon, null,
                        new RectF(r.centerX() - 20, r.centerY() - 20,
                                r.centerX() + 20, r.centerY() + 20), p);
                text(c, "полить", r.centerX(), r.top + 26, 14, Sprites.CYAN, Paint.Align.CENTER);
            } else if (st == 2) {
                p.setColor(Sprites.GREEN);
                c.drawRect(r.centerX() - 2, r.centerY() - 16, r.centerX() + 2, r.bottom - 42, p);
                c.drawRect(r.centerX() - 14, r.centerY() - 6, r.centerX() - 2, r.centerY() - 2, p);
                c.drawRect(r.centerX() + 2, r.centerY() - 12, r.centerX() + 14, r.centerY() - 8, p);
                text(c, "полить", r.centerX(), r.top + 26, 14, Sprites.CYAN, Paint.Align.CENTER);
            } else {
                float sz = st == 4 ? 92 : 68;
                c.drawBitmap(Sprites.plant(plotPlants[i]), null,
                        new RectF(r.centerX() - sz / 2, r.centerY() - sz / 2 + 10,
                                r.centerX() + sz / 2, r.centerY() + sz / 2 + 10), p);
                if (st == 3) {
                    text(c, "полить", r.centerX(), r.top + 26, 14, Sprites.CYAN, Paint.Align.CENTER);
                } else {
                    text(c, "собрать!", r.centerX(), r.top + 26, 14,
                            Sprites.GOLD, Paint.Align.CENTER);
                }
            }
        }
        text(c, "Сажай семена и поливай всходы", VW / 2f, 605, 15,
                Sprites.MUTED, Paint.Align.CENTER);
        text(c, "3 полива — аномальное растение", VW / 2f, 630, 15,
                Sprites.MUTED, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
        button(c, bToCollect, "КОЛЛЕКЦИЯ", false, Sprites.GOLD);
    }

    private int BROWN() { return Sprites.BROWN; }

    private void drawCollect(Canvas c) {
        text(c, "КОЛЛЕКЦИЯ", VW / 2f, 70, 30, Sprites.TEXT, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
        int[] codes = collectionCodes();
        if (codes.length == 0) {
            text(c, "Пока пусто", VW / 2f, 340, 24, Sprites.MUTED, Paint.Align.CENTER);
            text(c, "Вырасти растения в огороде", VW / 2f, 380, 17,
                    Sprites.MUTED, Paint.Align.CENTER);
        }
        int shown = Math.min(12, codes.length);
        for (int i = 0; i < shown; i++) {
            int col = i % 4, row = i / 4;
            float x = 22 + col * 114, y = 130 + row * 175;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Sprites.PANEL);
            c.drawRoundRect(x, y, x + 106, y + 158, 8, 8, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2);
            p.setColor(Sprites.PANEL2);
            c.drawRoundRect(x, y, x + 106, y + 158, 8, 8, p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(1);
            c.drawBitmap(Sprites.plant(codes[i]), null,
                    new RectF(x + 12, y + 6, x + 94, y + 88), p);
            String nm = Sprites.plantName(codes[i]);
            if (nm.length() > 12) nm = nm.substring(0, 12);
            text(c, nm, x + 53, y + 130, 11, Sprites.TEXT, Paint.Align.CENTER);
        }
        text(c, "Всего: " + codes.length + " • v" + VERSION, VW / 2f, 690, 15,
                Sprites.MUTED, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
    }

    private void drawHelp(Canvas c) {
        text(c, "КАК ИГРАТЬ", VW / 2f, 80, 28, Sprites.TEXT, Paint.Align.CENTER);
        String[] lines = {
                "1. Меняй местами соседние",
                "   пиксели так, чтобы",
                "   собрать ряд из трёх.",
                "",
                "2. За очки открывай",
                "   новые уровни и получай",
                "   семена в награду.",
                "",
                "3. В огороде посади семя,",
                "   поливай трижды — вырастет",
                "   аномальное растение.",
                "",
                "4. Собирай растения в",
                "   коллекцию. Всего 8",
                "   палитр и 4 формы!"
        };
        int y = 140;
        for (String l : lines) {
            boolean numbered = l.length() > 1 && l.charAt(1) == '.';
            text(c, l, 30, y, 18, numbered ? Sprites.GOLD : Sprites.TEXT, Paint.Align.LEFT);
            y += 33;
        }
        button(c, bBackTop, "←", false, Sprites.GOLD);
        button(c, bBackLow, "ПОНЯТНО", true, Sprites.GOLD);
    }

    private void drawToast(Canvas c) {
        float alpha = Math.min(1f, toastT / 250f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(((int) (210 * alpha)) << 24 | (Sprites.PANEL & 0xFFFFFF));
        c.drawRoundRect(new RectF(24, 730, 456, 782), 10, 10, p);
        text(c, toast, VW / 2f, 764, 17, Sprites.TEXT, Paint.Align.CENTER);
    }
}
