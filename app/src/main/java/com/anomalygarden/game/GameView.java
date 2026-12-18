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

import java.util.ArrayList;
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
    static final long WATER_COOLDOWN = 60000L;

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

    static final class Particle {
        float x, y, vx, vy, life, maxLife;
        int color;

        Particle(float x, float y, float vx, float vy, int color) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.color = color; this.life = 700; this.maxLife = 700;
        }
    }

    private static final int[] TILE_COLORS = {
            Sprites.CYAN, Sprites.RED, Sprites.GREEN,
            Sprites.CREAM, Sprites.BONE, Sprites.PURPLE
    };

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
    private final ArrayList<Particle> particles = new ArrayList<>();

    private Screen screen = Screen.MENU;
    private Phase phase = Phase.IDLE;
    private int seeds, unlocked, level = 1, score, moves, target;
    private int selR = -1, selC = -1;
    private int timer = 0, combo = 0;
    private int sw1r, sw1c, sw2r, sw2c;
    private int[] plots = new int[6];
    private int[] plotPlants = new int[6];
    private long[] plotWaterAt = new long[6];
    private String collection = "";
    private int plotAnim = 0, seedFlash = 0, waterPulse = 0;
    private int lastSeeds = -1;
    private String toast = "";
    private int toastT = 0;
    private float starT = 0f;
    private final int menuPlantCode;

    private final float[] starX = new float[56];
    private final float[] starY = new float[56];
    private final float[] moteX = new float[14];
    private final float[] moteY = new float[14];

    private float collectScroll = 0f;
    private float lastTouchY = 0f, downY = 0f;
    private boolean dragging = false;
    private RectF pressed = null;

    private final RectF bPlay = new RectF(130, 340, 350, 398);
    private final RectF bGarden = new RectF(130, 414, 350, 472);
    private final RectF bCollect = new RectF(130, 488, 350, 546);
    private final RectF bHelp = new RectF(130, 562, 350, 620);
    private final RectF bBackTop = new RectF(24, 28, 132, 72);
    private final RectF bBackLow = new RectF(30, 716, 190, 766);
    private final RectF bToCollect = new RectF(290, 716, 450, 766);
    private final RectF bScrollUp = new RectF(252, 716, 344, 766);
    private final RectF bScrollDown = new RectF(356, 716, 450, 766);
    private final RectF bGameBack = new RectF(40, 620, 190, 675);
    private final RectF bGameRetry = new RectF(290, 620, 440, 675);
    private final RectF bWinNext = new RectF(80, 492, 230, 548);
    private final RectF bWinGarden = new RectF(250, 492, 400, 548);
    private final RectF bWinMenu = new RectF(80, 556, 400, 606);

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
        for (int i = 0; i < moteX.length; i++) {
            moteX[i] = rnd.nextInt(VW);
            moteY[i] = rnd.nextInt(VH);
        }
        load();
        menuPlantCode = randomCode() | (1 << 8) | (3 << 13);
        startLevel(level);
        screen = Screen.MENU;
    }

    // ----------数据存储----------

    private void load() {
        seeds = prefs.getInt("seeds", 5);
        lastSeeds = seeds;
        unlocked = prefs.getInt("unlocked", 1);
        readInts("plots", plots);
        readInts("plotPlants", plotPlants);
        String wa = prefs.getString("waterAt", null);
        if (wa != null) {
            String[] parts = wa.split(",");
            for (int i = 0; i < 6 && i < parts.length; i++) {
                try { plotWaterAt[i] = Long.parseLong(parts[i]); } catch (Exception ignored) {}
            }
        }
        collection = prefs.getString("collection", "");
    }

    private void readInts(String key, int[] dst) {
        String s = prefs.getString(key, null);
        if (s == null) return;
        String[] parts = s.split(",");
        for (int i = 0; i < dst.length && i < parts.length; i++) {
            try { dst[i] = Integer.parseInt(parts[i]); } catch (Exception ignored) {}
        }
    }

    private void save() {
        StringBuilder ps = new StringBuilder(), pp = new StringBuilder(), wa = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) { ps.append(','); pp.append(','); wa.append(','); }
            ps.append(plots[i]);
            pp.append(plotPlants[i]);
            wa.append(plotWaterAt[i]);
        }
        prefs.edit()
                .putInt("seeds", seeds)
                .putInt("unlocked", unlocked)
                .putString("plots", ps.toString())
                .putString("plotPlants", pp.toString())
                .putString("waterAt", wa.toString())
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
        if (seedFlash > 0) seedFlash -= 16;
        if (waterPulse > 0) waterPulse -= 16;
        if (seeds != lastSeeds) {
            lastSeeds = seeds;
            seedFlash = 420;
        }
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle q = particles.get(i);
            q.x += q.vx;
            q.y += q.vy;
            q.vy += 0.14f;
            q.life -= 16;
            if (q.life <= 0) particles.remove(i);
        }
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
                    spawnForMarked();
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
                    spawnForMarked();
                    phase = Phase.CLEAR;
                    timer = 190;
                } else {
                    finishTurn();
                }
            }
        }
    }

    private void spawnForMarked() {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (!marked[r][c] || cells[r][c] == null) continue;
                float x = BX + c * STRIDE + CELL / 2f;
                float y = BY + r * STRIDE + CELL / 2f;
                int col = TILE_COLORS[cells[r][c].type];
                for (int k = 0; k < 3; k++) {
                    particles.add(new Particle(x, y,
                            (rnd.nextFloat() - 0.5f) * 5f,
                            (rnd.nextFloat() - 0.5f) * 5f - 1f, col));
                }
            }
        }
        if (particles.size() > 120) particles.subList(0, particles.size() - 120).clear();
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
            // Награда за уровень — ровно одно семя.
            int reward = 1;
            seeds += reward;
            if (level + 1 > unlocked) unlocked = Math.min(MAX_LEVEL, level + 1);
            save();
            say("+1 семя! Уровень " + level + " пройден");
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
        particles.clear();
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
                cells[r][c] = new Cell(rnd.nextInt(6), c, r - write - 1);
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

    /** Редкость: 60% обычный, 27% редкий, 10% эпический, 3% легендарный. */
    private int randomCode() {
        int roll = rnd.nextInt(100);
        int rarity;
        if (roll < 60) rarity = 0;
        else if (roll < 87) rarity = 1;
        else if (roll < 97) rarity = 2;
        else rarity = 3;
        return rnd.nextInt(1 << 13) | (rarity << 13);
    }

    private long waterRemain(int i) {
        long remain = plotWaterAt[i] + WATER_COOLDOWN - System.currentTimeMillis();
        return remain > 0 ? remain : 0;
    }

    private void tapPlot(int i) {
        if (plotAnim > 0) return;
        int st = plots[i];
        long now = System.currentTimeMillis();
        if (st == 0) {
            // Исправление: семя списывается при посадке и сразу сохраняется.
            if (seeds < 1) {
                say("Нет семян! Пройди уровень");
                return;
            }
            seeds = seeds - 1;
            plots[i] = 1;
            plotPlants[i] = randomCode();
            plotWaterAt[i] = now - WATER_COOLDOWN; // первый полив сразу
            say("Посеяно. Осталось семян: " + seeds);
        } else if (st < 4) {
            long remain = waterRemain(i);
            if (remain > 0) {
                say("Полив через " + ((remain + 999) / 1000) + " с");
                return;
            }
            plots[i] = st + 1;
            plotWaterAt[i] = now;
            waterPulse = 260;
            say(plots[i] == 4 ? "Созрело: " + Sprites.plantName(plotPlants[i])
                    : "Полито! Осталось поливов: " + (4 - plots[i]));
        } else {
            int code = plotPlants[i];
            if (!collection.isEmpty()) collection += ",";
            collection += code;
            plots[i] = 0;
            plotPlants[i] = 0;
            plotWaterAt[i] = 0;
            // Возврат семени при сборе урожая не производится: семена дают уровни.
            say("Собрано: " + Sprites.rarityName(Sprites.rarityOf(code))
                    + " " + Sprites.plantName(code));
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

    private float maxCollectScroll() {
        int rows = (collectionCodes().length + 3) / 4;
        return Math.max(0f, 130 + rows * 168f - 700f);
    }

    private void say(String s) { toast = s; toastT = 2200; }

    // ----------ввод----------

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        float s = Math.min(getWidth() / (float) VW, getHeight() / (float) VH);
        float ox = (getWidth() - VW * s) / 2f;
        float oy = (getHeight() - VH * s) / 2f;
        float x = (e.getX() - ox) / s;
        float y = (e.getY() - oy) / s;

        if (action == MotionEvent.ACTION_DOWN) {
            pressed = findPressed(x, y);
            downY = lastTouchY = y;
            dragging = false;
            dispatchDown(x, y);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (screen == Screen.COLLECT) {
                if (Math.abs(y - downY) > 8) dragging = true;
                if (dragging) {
                    collectScroll = clampScroll(collectScroll - (y - lastTouchY));
                    lastTouchY = y;
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pressed = null;
        }
        invalidate();
        return true;
    }

    private float clampScroll(float v) {
        return Math.max(0f, Math.min(maxCollectScroll(), v));
    }

    private RectF findPressed(float x, float y) {
        RectF[] rects;
        switch (screen) {
            case MENU: rects = new RectF[]{bPlay, bGarden, bCollect, bHelp}; break;
            case LEVELS: rects = new RectF[]{bBackTop}; break;
            case GAME:
                if (phase == Phase.WIN) rects = new RectF[]{bWinNext, bWinGarden, bWinMenu};
                else if (phase == Phase.LOSE) rects = new RectF[]{bGameRetry, bGameBack};
                else rects = new RectF[]{bGameBack, bGameRetry};
                break;
            case GARDEN: rects = new RectF[]{bBackTop, bToCollect}; break;
            case COLLECT: rects = new RectF[]{bBackTop, bBackLow, bScrollUp, bScrollDown}; break;
            default: rects = new RectF[]{bBackTop, bBackLow}; break;
        }
        for (RectF r : rects) if (r.contains(x, y)) return r;
        return null;
    }

    private void dispatchDown(float x, float y) {
        switch (screen) {
            case MENU:
                if (bPlay.contains(x, y)) screen = Screen.LEVELS;
                else if (bGarden.contains(x, y)) screen = Screen.GARDEN;
                else if (bCollect.contains(x, y)) { screen = Screen.COLLECT; collectScroll = 0; }
                else if (bHelp.contains(x, y)) screen = Screen.HELP;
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
                if (bToCollect.contains(x, y)) { screen = Screen.COLLECT; collectScroll = 0; break; }
                for (int i = 0; i < 6; i++) {
                    if (plotRect(i).contains(x, y)) { tapPlot(i); break; }
                }
                break;
            case COLLECT:
                if (bBackTop.contains(x, y) || bBackLow.contains(x, y)) {
                    screen = Screen.MENU;
                } else if (bScrollUp.contains(x, y)) {
                    collectScroll = clampScroll(collectScroll - 168);
                } else if (bScrollDown.contains(x, y)) {
                    collectScroll = clampScroll(collectScroll + 168);
                } else if (!dragging) {
                    float cy = y + collectScroll;
                    if (cy >= 130) {
                        int row = (int) ((cy - 130) / 168f);
                        int col = (int) ((x - 22) / 114f);
                        if (col >= 0 && col < 4) {
                            int idx = row * 4 + col;
                            int[] codes = collectionCodes();
                            if (idx >= 0 && idx < codes.length) {
                                say(Sprites.rarityName(Sprites.rarityOf(codes[idx]))
                                        + " " + Sprites.plantName(codes[idx]));
                            }
                        }
                    }
                }
                break;
            case HELP:
                if (bBackTop.contains(x, y) || bBackLow.contains(x, y)) screen = Screen.MENU;
                break;
        }
    }

    private void touchGame(float x, float y) {
        if (phase == Phase.WIN) {
            if (bWinNext.contains(x, y)) {
                if (level < MAX_LEVEL) startLevel(level + 1);
                else screen = Screen.LEVELS;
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
        p.setColor(0x081226);
        c.drawRect(0, 0, VW, VH / 2, p);
        p.setColor(0x0A0A1E);
        c.drawRect(0, VH / 2, VW, VH, p);
        // туманные полосы
        for (int i = 0; i < 5; i++) {
            float y = 90 + i * 150 + (float) Math.sin(starT * 0.3f + i) * 18;
            p.setColor(i % 2 == 0 ? 0x0C2540 : 0x150F30);
            c.drawRect(0, y, VW, y + 60, p);
        }
        // сетка
        p.setColor(0x0D1B33);
        for (int x = 0; x < VW; x += 40) c.drawRect(x, 0, x + 1, VH, p);
        for (int y = 0; y < VH; y += 40) c.drawRect(0, y, VW, y + 1, p);
        // звёзды
        for (int i = 0; i < starX.length; i++) {
            float a = 70 + 170 * (0.5f + 0.5f * (float) Math.sin(starT * 1.5f + i));
            p.setColor((((int) a) << 24) | 0xB9D4FF);
            float yy = (starY[i] + starT * (2 + i % 5)) % VH;
            int sz = (i % 7 == 0) ? 3 : 2;
            c.drawRect(starX[i], yy, starX[i] + sz, yy + sz, p);
        }
        // дрейфующие частицы аномалии
        for (int i = 0; i < moteX.length; i++) {
            float mx = (moteX[i] + starT * (6 + i % 3) * 4) % (VW + 40) - 20;
            float my = moteY[i] + (float) Math.sin(starT + i) * 14;
            p.setColor((i % 2 == 0 ? 0x33B48CFF : 0x33FF8FD0));
            c.drawRect(mx, my, mx + 3, my + 3, p);
        }
        p.setColor(0xFF141B34);
        c.drawRect(0, VH - 24, VW, VH, p);
        p.setColor(0xFF2A3866);
        c.drawRect(0, VH - 24, VW, VH - 22, p);
    }

    private void text(Canvas c, String s, float x, float y, float size, int col, Paint.Align al) {
        tp.setTextSize(size);
        tp.setTextAlign(al);
        tp.setColor(0xFF05070D);
        c.drawText(s, x + 2, y + 2, tp);
        tp.setColor(col);
        c.drawText(s, x, y, tp);
    }

    private void panel(Canvas c, RectF r, int accent) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99070B14);
        c.drawRoundRect(new RectF(r.left + 4, r.top + 4, r.right + 4, r.bottom + 4), 12, 12, p);
        p.setColor(Sprites.PANEL);
        c.drawRoundRect(r, 12, 12, p);
        p.setColor(0xFF242F52);
        c.drawRect(r.left + 8, r.top + 2, r.right - 8, r.top + 5, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(accent);
        c.drawRoundRect(r, 12, 12, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
    }

    private void button(Canvas c, RectF r, String label, boolean on, int col) {
        boolean down = pressed == r;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99070B14);
        c.drawRoundRect(new RectF(r.left + 3, r.top + 4, r.right + 3, r.bottom + 4), 9, 9, p);
        p.setColor(!on ? 0xFF141C34 : (down ? shade(col, 0.72f) : col));
        c.drawRoundRect(r, 9, 9, p);
        p.setColor(!on ? 0xFF303D66 : 0x77FFFFFF);
        c.drawRect(r.left + 5, r.top + 2, r.right - 5, r.top + 4, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(on ? 0xFFFFFFFF : Sprites.PANEL2);
        c.drawRoundRect(r, 9, 9, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
        text(c, label, r.centerX(), r.centerY() + 7, 20,
                on ? Sprites.INK : Sprites.TEXT, Paint.Align.CENTER);
    }

    private int shade(int color, float f) {
        int a = color >>> 24;
        int rr = Math.min(255, (int) (((color >> 16) & 0xFF) * f));
        int gg = Math.min(255, (int) (((color >> 8) & 0xFF) * f));
        int bb = Math.min(255, (int) ((color & 0xFF) * f));
        return (a << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private void drawMenu(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.PURPLE);
        c.drawRect(0, 0, VW, 6, p);
        p.setColor(Sprites.GOLD);
        c.drawRect(0, 6, VW, 8, p);

        text(c, "АНОМАЛЬНЫЙ", VW / 2f, 92, 34, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "САД", VW / 2f, 132, 42, Sprites.GOLD, Paint.Align.CENTER);
        panel(c, new RectF(186, 146, 294, 174), Sprites.PURPLE);
        text(c, "v" + VERSION, 240, 165, 15, Sprites.CYAN, Paint.Align.CENTER);

        panel(c, new RectF(150, 186, 330, 314), Sprites.PANEL2);
        c.drawBitmap(Sprites.plant(menuPlantCode), null, new RectF(168, 194, 312, 306), p);
        text(c, "ЛЕГЕНДАРНЫЙ ОБРАЗЕЦ", 240, 300, 10, Sprites.GOLD, Paint.Align.CENTER);

        panel(c, new RectF(60, 326, 420, 332 + 6), Sprites.GREEN);
        c.drawBitmap(Sprites.seedIcon, null, new RectF(70, 331, 96, 357), p);
        text(c, "Семян: " + seeds, 112, 350, 18, Sprites.GREEN, Paint.Align.LEFT);
        text(c, "Уровней: " + unlocked + "/" + MAX_LEVEL, 410, 350, 16,
                Sprites.MUTED, Paint.Align.RIGHT);

        button(c, bPlay, "ИГРАТЬ", true, Sprites.GOLD);
        button(c, bGarden, "ОГОРОД", false, Sprites.GREEN);
        button(c, bCollect, "КОЛЛЕКЦИЯ", false, Sprites.CYAN);
        button(c, bHelp, "КАК ИГРАТЬ", false, Sprites.PURPLE);

        panel(c, new RectF(38, 636, 442, 684), Sprites.PANEL2);
        for (int r = 0; r < 4; r++) {
            c.drawBitmap(Sprites.gems[r], null, new RectF(52 + r * 98, 646, 74 + r * 98, 668), p);
            text(c, Sprites.rarityName(r), 82 + r * 98, 662, 10,
                    Sprites.rarityColor(r), Paint.Align.LEFT);
        }
        text(c, "Пиксельный три-в-ряд • v" + VERSION, VW / 2f, 706, 14,
                Sprites.MUTED, Paint.Align.CENTER);
    }

    private RectF levelRect(int i) {
        int col = i % 4, row = i / 4;
        float x = 54 + col * 96, y = 160 + row * 94;
        return new RectF(x, y, x + 84, y + 82);
    }

    private void drawLevels(Canvas c) {
        panel(c, new RectF(20, 18, 460, 142), Sprites.PANEL2);
        text(c, "ВЫБОР УРОВНЯ", VW / 2f, 62, 28, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.seedIcon, null, new RectF(150, 82, 172, 104), p);
        text(c, "× " + seeds, 182, 101, 17, Sprites.GREEN, Paint.Align.LEFT);
        text(c, "1 семя за уровень", 430, 101, 14, Sprites.GOLD, Paint.Align.RIGHT);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        for (int i = 0; i < MAX_LEVEL; i++) {
            RectF r = levelRect(i);
            boolean open = i + 1 <= unlocked;
            boolean current = i + 1 == unlocked;
            int col = current ? Sprites.GOLD : (open ? Sprites.GREEN : Sprites.PANEL2);
            button(c, r, String.valueOf(i + 1), open, col);
            if (!open) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xB00B0F1A);
                c.drawRoundRect(r, 9, 9, p);
                c.drawBitmap(Sprites.lockIcon, null,
                        new RectF(r.centerX() - 13, r.centerY() - 20,
                                r.centerX() + 13, r.centerY() + 6), p);
                p.setStyle(Paint.Style.FILL);
            } else if (current) {
                c.drawBitmap(Sprites.starIcon, null,
                        new RectF(r.right - 24, r.top + 2, r.right - 6, r.top + 20), p);
            }
        }
        panel(c, new RectF(40, 736, 440, 758), Sprites.PANEL2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.GREEN);
        c.drawRect(42, 738, 42 + 396f * unlocked / MAX_LEVEL, 756, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawGame(Canvas c) {
        panel(c, new RectF(24, 16, 456, 128), Sprites.PANEL2);
        text(c, "УРОВЕНЬ " + level, 240, 52, 27, Sprites.TEXT, Paint.Align.CENTER);
        p.setStyle(Paint.Style.FILL);
        p.setColor(moves <= 5 ? Sprites.RED : Sprites.GOLD);
        c.drawRect(40, 66, 44, 86, p);
        text(c, "ХОДЫ " + moves, 54, 83, 17,
                moves <= 5 ? Sprites.RED : Sprites.GOLD, Paint.Align.LEFT);
        text(c, score + " / " + target, 436, 83, 17, Sprites.TEXT, Paint.Align.RIGHT);
        RectF bar = new RectF(40, 98, 440, 118);
        p.setColor(0xFF0B0F1A);
        c.drawRect(bar, p);
        float fill = 400f * Math.min(1f, (float) score / target);
        p.setColor(Sprites.GREEN);
        c.drawRect(40, 98, 40 + fill, 118, p);
        p.setColor(0x55FFFFFF);
        c.drawRect(40, 98, 40 + fill, 101, p);
        for (int i = 1; i < 10; i++) {
            p.setColor(0x880B0F1A);
            c.drawRect(40 + i * 40f, 98, 41 + i * 40f, 118, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(Sprites.PANEL2);
        c.drawRect(bar, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);

        panel(c, new RectF(BX - 10, BY - 10, BX + SIZE * STRIDE - GAP + 10,
                BY + SIZE * STRIDE - GAP + 10), Sprites.PANEL2);
        for (RectF bolt : new RectF[]{
                new RectF(BX - 8, BY - 8, BX - 1, BY - 1),
                new RectF(BX + SIZE * STRIDE - GAP + 1, BY - 8, BX + SIZE * STRIDE - GAP + 8, BY - 1),
                new RectF(BX - 8, BY + SIZE * STRIDE - GAP + 1, BX - 1, BY + SIZE * STRIDE - GAP + 8),
                new RectF(BX + SIZE * STRIDE - GAP + 1, BY + SIZE * STRIDE - GAP + 1,
                        BX + SIZE * STRIDE - GAP + 8, BY + SIZE * STRIDE - GAP + 8)}) {
            p.setColor(Sprites.GOLD);
            c.drawRect(bolt, p);
        }

        for (int r = 0; r < SIZE; r++) {
            for (int col = 0; col < SIZE; col++) {
                float x = BX + col * STRIDE;
                float y = BY + r * STRIDE;
                p.setStyle(Paint.Style.FILL);
                p.setColor(((r + col) % 2 == 0) ? Sprites.SHADOW : 0xFF17213C);
                c.drawRect(x, y, x + CELL, y + CELL, p);
                p.setColor(0xFF0A0E1A);
                c.drawRect(x, y + CELL - 2, x + CELL, y + CELL, p);
                Cell cell = cells[r][col];
                if (cell == null) continue;
                float bob = 1.2f * (float) Math.sin(starT * 2f + r * 0.7f + col * 0.5f);
                if (cell.scale > 0.02f) {
                    float sz = CELL * cell.scale;
                    float off = (CELL - sz) / 2f;
                    c.drawBitmap(Sprites.tiles[cell.type], null,
                            new RectF(x + off, y + off + bob, x + off + sz, y + off + sz + bob), p);
                }
            }
        }
        p.setStyle(Paint.Style.FILL);
        if (selR >= 0) {
            float pulse = 2f + 1.5f * (float) Math.sin(starT * 7f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 + pulse);
            p.setColor(Sprites.GOLD);
            c.drawRect(BX + selC * STRIDE + 1, BY + selR * STRIDE + 1,
                    BX + selC * STRIDE + CELL - 1, BY + selR * STRIDE + CELL - 1, p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(1);
        }
        for (Particle q : particles) {
            int alpha = Math.max(0, (int) (255 * q.life / q.maxLife));
            p.setColor((alpha << 24) | (q.color & 0xFFFFFF));
            c.drawRect(q.x, q.y, q.x + 4, q.y + 4, p);
        }
        if (combo > 1 && phase == Phase.CLEAR) {
            text(c, "КОМБО ×" + combo, VW / 2f, 168, 20, Sprites.GOLD, Paint.Align.CENTER);
        }

        button(c, bGameBack, "МЕНЮ", false, Sprites.GOLD);
        button(c, bGameRetry, "ЗАНОВО", false, Sprites.PURPLE);
        text(c, "Меняй соседние пиксели — собери ряд из трёх", VW / 2f, 704, 13,
                Sprites.MUTED, Paint.Align.CENTER);
        text(c, "v" + VERSION, VW / 2f, 782, 13, Sprites.MUTED, Paint.Align.CENTER);

        if (phase == Phase.WIN) {
            p.setColor(0xDD070B14);
            c.drawRect(0, 0, VW, VH, p);
            panel(c, new RectF(46, 196, 434, 622), Sprites.GOLD);
            c.drawBitmap(Sprites.starIcon, null, new RectF(222, 214, 258, 250), p);
            text(c, "УРОВЕНЬ ПРОЙДЕН!", VW / 2f, 292, 27, Sprites.GREEN, Paint.Align.CENTER);
            text(c, "Очки: " + score, VW / 2f, 336, 20, Sprites.TEXT, Paint.Align.CENTER);
            c.drawBitmap(Sprites.seedIcon, null, new RectF(188, 352, 218, 382), p);
            text(c, "+1 семя в огород", 228, 374, 19, Sprites.GOLD, Paint.Align.LEFT);
            text(c, "Открыт уровень " + Math.min(MAX_LEVEL, level + 1), VW / 2f, 420, 15,
                    Sprites.MUTED, Paint.Align.CENTER);
            button(c, bWinNext, "ДАЛЬШЕ", true, Sprites.GOLD);
            button(c, bWinGarden, "ОГОРОД", false, Sprites.GREEN);
            button(c, bWinMenu, "В МЕНЮ", false, Sprites.PANEL2);
        } else if (phase == Phase.LOSE) {
            p.setColor(0xDD070B14);
            c.drawRect(0, 0, VW, VH, p);
            panel(c, new RectF(46, 236, 434, 606), Sprites.RED);
            text(c, "ХОДОВ НЕ ОСТАЛОСЬ", VW / 2f, 310, 25, Sprites.RED, Paint.Align.CENTER);
            text(c, "Счёт: " + score + " из " + target, VW / 2f, 360, 20,
                    Sprites.TEXT, Paint.Align.CENTER);
            text(c, "Попробуй собрать больше комбо", VW / 2f, 400, 14,
                    Sprites.MUTED, Paint.Align.CENTER);
            button(c, bGameRetry, "ЕЩЁ РАЗ", true, Sprites.GOLD);
            button(c, bGameBack, "В МЕНЮ", false, Sprites.PANEL2);
        }
    }

    private RectF plotRect(int i) {
        int col = i % 3, row = i / 3;
        float x = 30 + col * 145, y = 180 + row * 200;
        return new RectF(x, y, x + 130, y + 170);
    }

    private void drawGarden(Canvas c) {
        panel(c, new RectF(20, 16, 460, 148), Sprites.GREEN);
        text(c, "ОГОРОД", VW / 2f, 58, 30, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.seedIcon, null, new RectF(140, 76, 166, 102), p);
        text(c, "× " + seeds, 174, 97, 18, seedFlash > 0 ? Sprites.GOLD : Sprites.GREEN,
                Paint.Align.LEFT);
        text(c, "Коллекция: " + collectionCodes().length, 430, 97, 14,
                Sprites.CYAN, Paint.Align.RIGHT);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        for (int i = 0; i < 6; i++) {
            RectF r = plotRect(i);
            int st = plots[i];
            // деревянная рамка
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF6B452C);
            c.drawRoundRect(new RectF(r.left - 3, r.top - 3, r.right + 3, r.bottom + 3), 8, 8, p);
            p.setColor(0xFF2E1D16);
            c.drawRoundRect(r, 7, 7, p);
            p.setColor(Sprites.PANEL);
            c.drawRoundRect(new RectF(r.left + 4, r.top + 4, r.right - 4, r.bottom - 4), 6, 6, p);
            p.setColor(Sprites.SOIL);
            c.drawRect(r.left + 8, r.bottom - 44, r.right - 8, r.bottom - 8, p);
            for (int g = 0; g < 5; g++) {
                p.setColor(g % 2 == 0 ? 0xFF703F2C : 0xFF45281D);
                c.drawRect(r.left + 10 + g * 22, r.bottom - 40, r.left + 17 + g * 22, r.bottom - 36, p);
            }
            p.setColor(0xFF3A2418);
            c.drawRect(r.left + 8, r.bottom - 45, r.right - 8, r.bottom - 43, p);

            if (st == 0) {
                p.setColor(0xFF334165);
                c.drawRoundRect(new RectF(r.centerX() - 18, r.centerY() - 22,
                        r.centerX() + 18, r.centerY() + 14), 6, 6, p);
                text(c, "+", r.centerX(), r.centerY() + 8, 38, Sprites.MUTED, Paint.Align.CENTER);
                text(c, "ПОСАДИТЬ · 1", r.centerX(), r.top + 24, 13,
                        Sprites.MUTED, Paint.Align.CENTER);
            } else if (st == 1) {
                c.drawBitmap(Sprites.seedIcon, null, new RectF(r.centerX() - 22,
                        r.centerY() - 22, r.centerX() + 22, r.centerY() + 18), p);
                text(c, "ПОЛИТЬ", r.centerX(), r.top + 24, 13, Sprites.CYAN, Paint.Align.CENTER);
            } else if (st == 2) {
                p.setColor(Sprites.GREEN);
                c.drawRect(r.centerX() - 3, r.centerY() - 14, r.centerX() + 3, r.bottom - 44, p);
                c.drawRect(r.centerX() - 17, r.centerY() - 6, r.centerX() - 3, r.centerY() - 2, p);
                c.drawRect(r.centerX() + 3, r.centerY() - 12, r.centerX() + 17, r.centerY() - 8, p);
                text(c, "ПОЛИТЬ", r.centerX(), r.top + 24, 13, Sprites.CYAN, Paint.Align.CENTER);
            } else {
                float sz = st == 4 ? 96 : 70;
                c.drawBitmap(Sprites.plant(plotPlants[i]), null,
                        new RectF(r.centerX() - sz / 2, r.centerY() - sz / 2 + 8,
                                r.centerX() + sz / 2, r.centerY() + sz / 2 + 8), p);
                int rar = Sprites.rarityOf(plotPlants[i]);
                c.drawBitmap(Sprites.gems[rar], null,
                        new RectF(r.right - 30, r.top + 8, r.right - 10, r.top + 28), p);
                text(c, st == 4 ? "СОБРАТЬ" : "ПОЛИТЬ", r.centerX(), r.top + 24, 13,
                        st == 4 ? Sprites.GOLD : Sprites.CYAN, Paint.Align.CENTER);
                if (st == 4) {
                    String nm = Sprites.plantName(plotPlants[i]);
                    if (nm.length() > 17) nm = nm.substring(0, 17);
                    text(c, nm, r.centerX(), r.bottom - 12, 10,
                            Sprites.rarityColor(rar), Paint.Align.CENTER);
                }
            }

            long remain = waterRemain(i);
            if (st >= 1 && st < 4 && remain > 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xCC070B14);
                c.drawRoundRect(new RectF(r.left + 4, r.top + 4, r.right - 4, r.bottom - 4), 6, 6, p);
                c.drawBitmap(Sprites.waterIcon, null, new RectF(r.centerX() - 17,
                        r.centerY() - 42, r.centerX() + 17, r.centerY() - 8), p);
                text(c, "ПОЛИВ ЧЕРЕЗ", r.centerX(), r.centerY() + 6, 12,
                        Sprites.CYAN, Paint.Align.CENTER);
                text(c, ((remain + 999) / 1000) + " с", r.centerX(), r.centerY() + 38, 22,
                        Sprites.GOLD, Paint.Align.CENTER);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3);
                p.setColor(Sprites.CYAN);
                c.drawArc(new RectF(r.centerX() - 26, r.centerY() - 6,
                        r.centerX() + 26, r.centerY() + 46), -90,
                        360f * (1f - remain / (float) WATER_COOLDOWN), false, p);
                p.setStyle(Paint.Style.FILL);
                p.setStrokeWidth(1);
            }
            if (waterPulse > 0 && st >= 2) {
                p.setColor(0x55FFFFFF);
                c.drawRect(r.left + 6, r.top + 6, r.right - 6, r.top + 9, p);
            }
        }

        panel(c, new RectF(24, 586, 456, 638), Sprites.PANEL2);
        text(c, "Полив раз в минуту · 3 полива до созревания", VW / 2f, 610, 14,
                Sprites.TEXT, Paint.Align.CENTER);
        text(c, "Редкость: обычный → легендарный", VW / 2f, 631, 12,
                Sprites.MUTED, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
        button(c, bToCollect, "КОЛЛЕКЦИЯ", false, Sprites.CYAN);
    }

    private void drawCollect(Canvas c) {
        panel(c, new RectF(20, 16, 460, 116), Sprites.CYAN);
        text(c, "КОЛЛЕКЦИЯ", VW / 2f, 58, 30, Sprites.TEXT, Paint.Align.CENTER);
        int[] codes = collectionCodes();
        int[] rarCount = new int[4];
        for (int code : codes) rarCount[Sprites.rarityOf(code)]++;
        for (int r = 0; r < 4; r++) {
            c.drawBitmap(Sprites.gems[r], null, new RectF(44 + r * 100, 78, 62 + r * 100, 96), p);
            text(c, "×" + rarCount[r], 70 + r * 100, 95, 13,
                    Sprites.rarityColor(r), Paint.Align.LEFT);
        }
        button(c, bBackTop, "←", false, Sprites.GOLD);

        c.save();
        c.clipRect(10, 124, 470, 704);
        c.translate(0, -collectScroll);
        if (codes.length == 0) {
            text(c, "Пока пусто", VW / 2f, 330, 25, Sprites.MUTED, Paint.Align.CENTER);
            text(c, "Вырасти растение в огороде", VW / 2f, 370, 16,
                    Sprites.MUTED, Paint.Align.CENTER);
        }
        for (int i = 0; i < codes.length; i++) {
            int col = i % 4, row = i / 4;
            float x = 22 + col * 114, y = 130 + row * 168;
            int rar = Sprites.rarityOf(codes[i]);
            int rc = Sprites.rarityColor(rar);
            panel(c, new RectF(x, y, x + 106, y + 156), rc);
            c.drawBitmap(Sprites.plant(codes[i]), null,
                    new RectF(x + 14, y + 8, x + 92, y + 86), p);
            c.drawBitmap(Sprites.gems[rar], null, new RectF(x + 6, y + 8, x + 26, y + 28), p);
            text(c, Sprites.rarityName(rar), x + 53, y + 104, 11, rc, Paint.Align.CENTER);
            String nm = Sprites.plantName(codes[i]);
            if (nm.length() > 13) nm = nm.substring(0, 13);
            text(c, nm, x + 53, y + 124, 10, Sprites.TEXT, Paint.Align.CENTER);
            text(c, "#" + (i + 1), x + 53, y + 145, 10, Sprites.MUTED, Paint.Align.CENTER);
        }
        c.restore();

        float max = maxCollectScroll();
        if (max > 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF0B0F1A);
            c.drawRoundRect(new RectF(472, 130, 478, 700), 3, 3, p);
            float h = 570f * 580f / (580f + max);
            float ty = 130 + (570f - h) * (collectScroll / max);
            p.setColor(Sprites.CYAN);
            c.drawRoundRect(new RectF(472, ty, 478, ty + h), 3, 3, p);
            p.setStyle(Paint.Style.FILL);
        }
        text(c, "Всего: " + codes.length + "  •  v" + VERSION, VW / 2f, 694, 13,
                Sprites.MUTED, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
        button(c, bScrollUp, "↑", false, Sprites.CYAN);
        button(c, bScrollDown, "↓", false, Sprites.CYAN);
    }

    private void drawHelp(Canvas c) {
        panel(c, new RectF(20, 16, 460, 104), Sprites.PURPLE);
        text(c, "КАК ИГРАТЬ", VW / 2f, 64, 28, Sprites.TEXT, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
        String[] lines = {
                "1. Меняй соседние пиксели,",
                "   чтобы собрать ряд из трёх.",
                "",
                "2. За каждый пройденный",
                "   уровень — 1 семя.",
                "",
                "3. В огороде посади семя и",
                "   поливай раз в минуту.",
                "   Три полива — растение!",
                "",
                "4. Растения бывают 4 rarity:",
                "   обычные, редкие, эпические",
                "   и легендарные. Собирай их!",
                "",
                "5. Коллекцию можно листать",
                "   свайпом или кнопками ↑↓."
        };
        int y = 136;
        for (String l : lines) {
            boolean numbered = l.length() > 1 && l.charAt(1) == '.';
            text(c, l, 32, y, 17, numbered ? Sprites.GOLD : Sprites.TEXT, Paint.Align.LEFT);
            y += 29;
        }
        button(c, bBackLow, "ПОНЯТНО", true, Sprites.GOLD);
    }

    private void drawToast(Canvas c) {
        float alpha = Math.min(1f, toastT / 260f);
        p.setStyle(Paint.Style.FILL);
        p.setColor((((int) (225 * alpha)) << 24) | (Sprites.PANEL & 0xFFFFFF));
        c.drawRoundRect(new RectF(20, 666, 460, 710), 10, 10, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(((int) (225 * alpha)) << 24 | Sprites.PANEL2);
        c.drawRoundRect(new RectF(20, 666, 460, 710), 10, 10, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
        text(c, toast, VW / 2f, 695, 15, Sprites.TEXT, Paint.Align.CENTER);
    }
}
