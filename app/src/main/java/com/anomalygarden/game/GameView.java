package com.anomalygarden.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Random;

/** Вся игра: меню, уровни, «три в ряд», огород, коллекция, команда и арена ауры. */
public class GameView extends View {
    static final String VERSION = "1.4.1";
    static final int VW = 480, VH = 800;
    static final int SIZE = 7;
    static final int CELL = 52, GAP = 4, STRIDE = CELL + GAP;
    static final int BX = (VW - (SIZE * CELL + (SIZE - 1) * GAP)) / 2;
    static final int BY = 185;
    static final int MAX_LEVEL = 500;
    static final int MAX_ARENA_LEVEL = 150;
    static final int TEAM_SIZE = 4;
    static final int MAX_PLANT_LEVEL = 10;
    static final long WATER_COOLDOWN = 60000L;

    static final int SPEC_NONE = 0, SPEC_H = 1, SPEC_V = 2, SPEC_BOMB = 3, SPEC_RAINBOW = 4;

    static final int BLOCK_ICE = 1, BLOCK_SAND = 2, BLOCK_FOSSIL = 3,
            BLOCK_CAGE = 4, BLOCK_BLACK = 5, BLOCK_STONE = 6,
            BLOCK_VINE = 7, BLOCK_BRAMBLE = 8;
    static final String[] THEME_NAMES = {
            "Классика", "Лёд", "Пески", "Окаменелости", "Клетки",
            "Тёмный блок", "Камни", "Заросли", "Колючки", "Хаос"
    };

    enum Screen { MENU, LEVELS, GAME, GARDEN, COLLECT, HELP, ARENA_LEVELS, TEAM, BATTLE }
    enum Phase { IDLE, SWAP, SWAPBACK, CLEAR, FALL, WIN, LOSE }

    static final class Cell {
        int type;
        int block = 0;
        int blockHp = 0;
        int special = SPEC_NONE; // бустер: 4 в ряд / квадрат / 5 в ряд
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

    /** Боевая единица: выращенное растение или враг. */
    static final class Fighter {
        int code;
        int hp, maxHp, atk;
        float x, y;
        int flash = 0;
        boolean enemy;

        Fighter(int code, boolean enemy, int hp, int atk) {
            this.code = code;
            this.enemy = enemy;
            this.hp = this.maxHp = hp;
            this.atk = atk;
        }

        boolean alive() { return hp > 0; }
    }

    private static final int[] TILE_COLORS = {
            Sprites.CYAN, Sprites.RED, Sprites.GREEN,
            Sprites.CREAM, Sprites.BONE, Sprites.PURPLE
    };

    private final SharedPreferences prefs;
    private final Paint p;
    private final Paint tp;
    private final Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG); // иконки бустеров
    private final Random rnd = new Random();
    private Random levelRnd = new Random();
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
    private int seeds, unlocked, aura, battleUnlocked;
    private int level = 1, score, moves, target;
    private int selR = -1, selC = -1;
    private int timer = 0, combo = 0;
    private int makeSpecR = -1, makeSpecC = -1, makeSpec = SPEC_NONE;
    private final ArrayList<int[]> pendingSpecs = new ArrayList<>(); // [r,c] бустеры к активации
    private int rainbowTarget = -1;
    private int sw1r, sw1c, sw2r, sw2c;
    private int[] plots = new int[6];
    private int[] plotPlants = new int[6];
    private long[] plotWaterAt = new long[6];
    private String collection = "";
    private String teamSaved = "";
    private String plantLevels = "";
    private int detailCode = -1;
    private int blocksLeft = 0;
    private int blackShotFlash = 0;
    private int plotAnim = 0, seedFlash = 0, waterPulse = 0, auraFlash = 0;
    private int lastSeeds = -1, lastAura = -1;
    private String toast = "";
    private int toastT = 0;
    private float starT = 0f;
    private final int menuPlantCode;

    private final ArrayList<Fighter> team = new ArrayList<>();
    private final ArrayList<Fighter> enemies = new ArrayList<>();
    private int battleLevel = 1, activeIdx = 0, battlePhase = 0, enemyTimer = 0;
    private int lastAuraGain = 0;

    private final float[] starX = new float[56];
    private final float[] starY = new float[56];
    private final float[] moteX = new float[18];
    private final float[] moteY = new float[18];
    private final float[] treeX = new float[14];
    private final float[] treeH = new float[14];

    private float collectScroll = 0f;
    private float teamScroll = 0f;
    private float lastTouchY = 0f, downY = 0f;
    private boolean dragging = false;
    private RectF pressed = null;

    private final RectF bPlay = new RectF(44, 372, 232, 428);
    private final RectF bArena = new RectF(248, 372, 436, 428);
    private final RectF bGarden = new RectF(44, 442, 232, 498);
    private final RectF bCollect = new RectF(248, 442, 436, 498);
    private final RectF bHelp = new RectF(44, 512, 436, 568);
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
    private final RectF bBattleNext = new RectF(60, 470, 226, 524);
    private final RectF bBattleAgain = new RectF(254, 470, 420, 524);
    private final RectF bBattleMenu = new RectF(120, 536, 360, 590);
    private final RectF bArenaTeam = new RectF(120, 700, 270, 748);
    private final RectF bTeamUp = new RectF(20, 702, 92, 754);
    private final RectF bTeamGo = new RectF(104, 702, 376, 754);
    private final RectF bTeamDown = new RectF(388, 702, 460, 754);
    private final RectF bUpgrade = new RectF(56, 560, 424, 616);
    private final RectF bUpgradeClose = new RectF(150, 628, 330, 678);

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
        for (int i = 0; i < treeX.length; i++) {
            treeX[i] = i * 38f - 12f;
            treeH[i] = 70 + rnd.nextInt(80);
        }
        load();
        menuPlantCode = randomCode() | (1 << 8) | (3 << 13);
        startLevel(level);
        screen = Screen.MENU;
    }

    // ----------хранение----------

    private void load() {
        seeds = prefs.getInt("seeds", 5);
        lastSeeds = seeds;
        unlocked = prefs.getInt("unlocked", 1);
        aura = prefs.getInt("aura", 0);
        lastAura = aura;
        battleUnlocked = prefs.getInt("battleUnlocked", 1);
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
        teamSaved = prefs.getString("team", "");
        plantLevels = prefs.getString("plantLevels", "");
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
                .putInt("aura", aura)
                .putInt("battleUnlocked", battleUnlocked)
                .putString("plots", ps.toString())
                .putString("plotPlants", pp.toString())
                .putString("waterAt", wa.toString())
                .putString("collection", collection)
                .putString("team", teamSaved)
                .putString("plantLevels", plantLevels)
                .apply();
    }

    /** Обработка системной кнопки «назад». */
    public boolean goBack() {
        if (detailCode >= 0) {
            detailCode = -1;
            pressed = null;
            return true;
        }
        if (screen == Screen.MENU) return false;
        screen = Screen.MENU;
        pressed = null;
        return true;
    }

    // ----------цикл----------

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
        if (auraFlash > 0) auraFlash -= 16;
        if (blackShotFlash > 0) blackShotFlash -= 16;
        if (blackShotFlash > 0 && blackShotFlash % 64 < 16) {
            int r = rnd.nextInt(SIZE), cc = rnd.nextInt(SIZE);
            Cell target = cells[r][cc];
            if (target != null && target.block == 0) {
                burst(BX + cc * STRIDE + CELL / 2f, BY + r * STRIDE + CELL / 2f, Sprites.PURPLE);
            }
        }
        if (seeds != lastSeeds) { lastSeeds = seeds; seedFlash = 420; }
        if (aura != lastAura) { lastAura = aura; auraFlash = 500; }
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle q = particles.get(i);
            q.x += q.vx;
            q.y += q.vy;
            q.vy += 0.14f;
            q.life -= 16;
            if (q.life <= 0) particles.remove(i);
        }
        for (Fighter f : team) if (f.flash > 0) f.flash -= 16;
        for (Fighter e : enemies) if (e.flash > 0) e.flash -= 16;
        if (screen == Screen.GAME) updateGame();
        if (screen == Screen.BATTLE && battlePhase == 1) updateEnemyTurn();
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
                boolean triggered = maybeTriggerSwappedSpecials();
                int n = findMatches();
                if (n > 0 || triggered) {
                    moves--;
                    combo = 1;
                    if (n > 0) findSpecCreations();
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
                    if (marked[r][c] && cells[r][c] != null && cells[r][c].block == 0)
                        cells[r][c].scale -= 0.075f;
                }
            }
            if (timer <= 0) {
                int cleared = 0;
                int auraGain = 0;
                boolean[][] hit = new boolean[SIZE][SIZE];
                // Создаём бустеры на местах спец-комбинаций.
                for (int[] sp : pendingSpecs) {
                    int rr = sp[0], cc = sp[1], spec = sp[2];
                    Cell cell = cells[rr][cc];
                    if (cell == null || cell.block != 0) continue;
                    cell.special = spec;
                    cell.scale = 1f;
                    marked[rr][cc] = false;
                    burst(BX + cc * STRIDE + CELL / 2f, BY + rr * STRIDE + CELL / 2f, Sprites.GOLD);
                    if (spec == SPEC_BOMB) say("Квадрат собран — бомба!");
                    else if (spec == SPEC_RAINBOW) say("Пятёрка — радуга!");
                    else say("Линия собрана — бустер!");
                    auraGain += 2; // за создание бустера
                }
                // Расширяем зону по уже отмеченным бустерам (цепная реакция).
                auraGain += expandMarkedSpecials();
                for (int r = 0; r < SIZE; r++) {
                    for (int c = 0; c < SIZE; c++) {
                        if (!marked[r][c]) continue;
                        Cell cell = cells[r][c];
                        if (cell == null) continue;
                        cleared++;
                        if (cell.block != 0) {
                            if (!hit[r][c]) { hit[r][c] = true; damageBlock(r, c, cell); }
                            continue;
                        }
                        if (cell.special != SPEC_NONE) {
                            // использование бустера (аура уже учтена в expandMarkedSpecials)
                            burst(BX + c * STRIDE + CELL / 2f, BY + r * STRIDE + CELL / 2f, Sprites.GOLD);
                        }
                        cells[r][c] = null;
                    }
                }
                // Блок рядом с собранным рядом тоже получает удар.
                for (int r = 0; r < SIZE; r++) {
                    for (int c = 0; c < SIZE; c++) {
                        if (hit[r][c]) continue;
                        Cell cell = cells[r][c];
                        if (cell == null || cell.block == 0) continue;
                        boolean near = (r > 0 && marked[r - 1][c]) || (r + 1 < SIZE && marked[r + 1][c])
                                || (c > 0 && marked[r][c - 1]) || (c + 1 < SIZE && marked[r][c + 1]);
                        if (near) { hit[r][c] = true; damageBlock(r, c, cell); }
                    }
                }
                score += cleared * 10 * combo;
                if (auraGain > 0) gainAura(auraGain, "бустер");
                pendingSpecs.clear();
                resolveBlackShots();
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
                    findSpecCreations();
                    spawnForMarked();
                    phase = Phase.CLEAR;
                    timer = 190;
                } else {
                    // Чёрный блок или падение могли оставить поле без хода — тасуем бесплатно.
                    if (!hasMove()) {
                        reshuffleBoard();
                        findMatches();
                    }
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

    private int blockColor(int b) {
        switch (b) {
            case BLOCK_ICE: return Sprites.CYAN;
            case BLOCK_SAND: return Sprites.GOLD;
            case BLOCK_FOSSIL: return Sprites.BONE;
            case BLOCK_CAGE: return Sprites.PURPLE;
            case BLOCK_BLACK: return Sprites.INK;
            case BLOCK_STONE: return 0xFF9AA3B2;
            case BLOCK_VINE: return Sprites.GREEN;
            case BLOCK_BRAMBLE: return Sprites.RED;
            default: return Sprites.TEXT;
        }
    }

    private String blockName(int b) {
        switch (b) {
            case BLOCK_ICE: return "Лёд";
            case BLOCK_SAND: return "Песок";
            case BLOCK_FOSSIL: return "Окаменелость";
            case BLOCK_CAGE: return "Клетка";
            case BLOCK_BLACK: return "Тёмный блок";
            case BLOCK_STONE: return "Камень";
            case BLOCK_VINE: return "Заросли";
            case BLOCK_BRAMBLE: return "Колючки";
            default: return "Блок";
        }
    }

    /** Сколько рядов рядом надо собрать, чтобы разрушить блок. */
    private int blockHpFor(int b) {
        switch (b) {
            case BLOCK_ICE: return 1;
            case BLOCK_CAGE: return 1;
            case BLOCK_SAND: return 2;
            case BLOCK_VINE: return 2;
            case BLOCK_FOSSIL: return 3;
            case BLOCK_BRAMBLE: return 3;
            case BLOCK_STONE: return 4;
            default: return 1;
        }
    }

    /** Разбиваем блок рядом собранным рядом. Чёрный блок не ломается — он стреляет. */
    private void damageBlock(int r, int c, Cell cell) {
        int b = cell.block;
        float cx = BX + c * STRIDE + CELL / 2f;
        float cy = BY + r * STRIDE + CELL / 2f;
        burst(cx, cy, blockColor(b));
        if (b == BLOCK_BLACK) return;
        cell.blockHp--;
        if (cell.blockHp > 0) {
            say(blockName(b) + ": ещё " + cell.blockHp + " попадания");
            return;
        }
        cell.block = 0;
        cell.blockHp = 0;
        blocksLeft = Math.max(0, blocksLeft - 1);
        score += 40 + b * 10;
        say(blockName(b) + " разрушен!");
    }

    /** Чёрный блок стреляет в случайную клетку, если ряд собран рядом с ним. */
    private void resolveBlackShots() {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                Cell cell = cells[r][c];
                if (cell == null || cell.block != BLOCK_BLACK) continue;
                boolean near = marked[r][c]
                        || (r > 0 && marked[r - 1][c]) || (r + 1 < SIZE && marked[r + 1][c])
                        || (c > 0 && marked[r][c - 1]) || (c + 1 < SIZE && marked[r][c + 1]);
                if (!near) continue;
                for (int tries = 0; tries < 30; tries++) {
                    int tr = rnd.nextInt(SIZE), tc = rnd.nextInt(SIZE);
                    Cell t = cells[tr][tc];
                    if (t == null || t.block != 0) continue;
                    burst(BX + tc * STRIDE + CELL / 2f, BY + tr * STRIDE + CELL / 2f, Sprites.PURPLE);
                    cells[tr][tc] = null;
                    blackShotFlash = 260;
                    say("Чёрный блок выстрелил!");
                    break;
                }
            }
        }
    }

    private int themeFor(int lv) {
        // На 500 уровнях темы повторяются, но раскладка всегда своя.
        if (lv == 1) return 0;
        int lane = (lv - 2) % 60;
        if (lane < 6) return 1; if (lane < 12) return 2; if (lane < 18) return 3;
        if (lane < 24) return 4; if (lane < 30) return 5; if (lane < 36) return 6;
        if (lane < 42) return 7; if (lane < 48) return 8; if (lane < 54) return 0;
        return 9; // хаос
    }

    private int blockTypeFor(int theme, int lv, int r, int c) {
        if (theme != 9) return theme;
        // Хаос/микс — детерминированный узор по уровню (одинаковый при каждом запуске).
        int x = Math.abs((lv * 13 + r * 7 + c * 11) % 8);
        return 1 + x;
    }

    private boolean levelFilled(int[] m, int r, int c) {
        if (r < 0 || r >= SIZE || c < 0 || c >= SIZE) return false;
        return m[r * SIZE + c] != 0;
    }

    /** Геометрическая фигура блоков для уровня — фиксированная, без рандома. */
    private int[] shapeForLevel(int lv) {
        int[] m = new int[SIZE * SIZE];
        if (lv <= 1) return m;
        int p = lv - 2; // 0..498
        int shape = p % 20;   // вид фигуры
        int rot = (p / 5) % 4;
        int s = (p / 20) % 8 + 1; // маркер заполнения
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                int rr = r, cc = c;
                if (rot == 1) { rr = c; cc = SIZE - 1 - r; }
                else if (rot == 2) { rr = SIZE - 1 - r; cc = SIZE - 1 - c; }
                else if (rot == 3) { rr = SIZE - 1 - c; cc = r; }
                boolean on = false;
                switch (shape) {
                    case 0: on = (r == 0 || r == 6 || c == 0 || c == 6); break; // рамка
                    case 1: on = (r == c || r + c == 6); break; // крест X
                    case 2: on = (r == 3 || c == 3); break; // плюс
                    case 3: on = (r == c); break; // диагональ
                    case 4: on = (r + c == 6); break; // обратная диагональ
                    case 5: on = ((r == 1 || r == 5) && c >= 1 && c <= 5) || ((c == 1 || c == 5) && r >= 1 && r <= 5); break; // ромб
                    case 6: on = (r == 0 || r == 6) && c >= 1 && c <= 5; break; // полосы верх/низ
                    case 7: on = (c == 0 || c == 6) && r >= 1 && r <= 5; break; // полосы лево/право
                    case 8: on = (r <= 2 && c <= 2) || (r >= 4 && c >= 4); break; // уголки
                    case 9: on = (r <= 2 && c >= 4) || (r >= 4 && c <= 2); break; // уголки 2
                    case 10: on = (r == 1 || r == 3 || r == 5) && (c == 1 || c == 3 || c == 5); break; // сетка
                    case 11: on = (r == 2 || r == 4) && c >= 1 && c <= 5; break; // две линии
                    case 12: on = (c == 2 || c == 4) && r >= 1 && r <= 5; break; // две колонки
                    case 13: on = (rr + cc < 4) || (rr + cc > 8); break; // треугольники
                    case 14: on = (Math.abs(r - 3) == 2 && Math.abs(c - 3) <= 2) || (Math.abs(c - 3) == 2 && Math.abs(r - 3) <= 2); break; // кольцо
                    case 15: on = (r == 3 && c >= 1 && c <= 5) || (c == 3 && r >= 1 && r <= 5) || (r == 1 && c == 3) || (r == 5 && c == 3); break; // снежинка
                    case 16: on = (r == 0 || r == 6 || c == 3); break; // буква П
                    case 17: on = (c == 0 || c == 6 || r == 3); break; // буква Н
                    case 18: on = (r == 0 && c <= 3) || (c == 0 && r <= 3) || (r == 6 && c >= 3) || (c == 6 && r >= 3) || (r == 3 && c == 3); break; // зигзаг
                    case 19: on = (r >= 2 && r <= 4 && c >= 2 && c <= 4) && !(r == 3 && c == 3); break; // центр-кольцо
                }
                if (on) m[r * SIZE + c] = s;
            }
        }
        // Босс-уровни плотнее, но не забивают поле.
        if (lv % 25 == 0) {
            m[3 * SIZE + 2] = s; m[3 * SIZE + 3] = s; m[3 * SIZE + 4] = s;
            m[2 * SIZE + 3] = s; m[4 * SIZE + 3] = s;
        }
        if (lv % 100 == 0) {
            for (int r = 1; r <= 5; r++) for (int c = 1; c <= 5; c++)
                if ((r + c) % 2 == 0) m[r * SIZE + c] = s;
        }
        m[3 * SIZE + 3] = 0; // центр всегда свободен

        // Ограничиваем число блоков: мягкий старт, максимум 18 на поздних уровнях.
        ArrayList<Integer> cand = new ArrayList<>();
        for (int i = 0; i < m.length; i++) if (m[i] != 0) cand.add(i);
        int max = 4 + Math.min(14, lv / 20);
        if (cand.size() > max) {
            boolean[] keep = new boolean[cand.size()];
            int step = cand.size() / max;
            int start = (int) (levelSeed(lv) % Math.max(1, step));
            for (int k = 0; k < max; k++) keep[(start + k * step) % cand.size()] = true;
            for (int i = 0; i < m.length; i++) m[i] = 0;
            for (int i = 0; i < cand.size(); i++) if (keep[i]) m[cand.get(i)] = s;
        }
        m[3 * SIZE + 3] = 0;
        return m;
    }

    private void finishTurn() {
        if (score >= target) {
            seeds += 1;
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

    // ----------поле----------

    /** Цель всегда достижима: 3-в-ряд даёт 30 очков, комбо и бустеры добавляют. */
    private int targetFor(int lv) {
        int moves = movesFor(lv);
        int perMove = 20 + Math.min(30, (int) (lv * 0.07f));
        return moves * perMove;
    }

    /** Ходов стало больше — уровень решается тактикой, а не невезением. */
    private int movesFor(int lv) {
        if (lv <= 40) return 34 - lv / 8;              // 34 → 29
        if (lv <= 150) return 29 - (lv - 40) / 22;     // 29 → 24
        if (lv <= 300) return 24 - (lv - 150) / 60;    // 24 → 22
        return Math.max(20, 22 - (lv - 300) / 100);    // 22 → 20
    }

    private void startLevel(int lv) {
        level = Math.max(1, Math.min(MAX_LEVEL, lv));
        target = targetFor(level);
        moves = movesFor(level);
        score = 0;
        combo = 0;
        selR = selC = -1;
        makeSpec = SPEC_NONE;
        pendingSpecs.clear();
        rainbowTarget = -1;
        phase = Phase.IDLE;
        particles.clear();
        // Детерминированный рандом уровня: раскладка и падение фишек одинаковые.
        levelRnd = new Random(levelSeed(level));
        genBoard();
    }

    private boolean makesMatch(int r, int c, int t) {
        if (c >= 2 && cells[r][c - 1] != null && cells[r][c - 2] != null
                && cells[r][c - 1].type == t && cells[r][c - 2].type == t) return true;
        return r >= 2 && cells[r - 1][c] != null && cells[r - 2][c] != null
                && cells[r - 1][c].type == t && cells[r - 2][c].type == t;
    }

    private void genBoard() {
        // Один уровень = одно поле. Повторяем до тех пор, пока нет готовых рядов
        // и есть хотя бы один честный ход. Если не получилось — включаем запасной узор.
        int attempt = 0;
        do {
            fillTypes(new Random(levelSeed(level) ^ ((long) attempt << 17)));
            placeBlocks();
            attempt++;
        } while ((boardHasMatch() || !hasMove()) && attempt < 120);
        if (boardHasMatch() || !hasMove()) makeGuaranteedPlayable();
        // Поток падения тоже привязан к уровню.
        levelRnd = new Random(levelSeed(level) ^ 0x9E3779B9L);
    }

    private void fillTypes(Random lr) {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                int t;
                int attempts = 0;
                do {
                    t = lr.nextInt(6);
                    attempts++;
                } while (attempts < 60 && makesMatch(r, c, t));
                cells[r][c] = new Cell(t, c, r);
            }
        }
    }

    /** Есть ли уже собранный ряд/квадрат до первого хода игрока. */
    private boolean boardHasMatch() {
        for (int r = 0; r < SIZE; r++) {
            int runType = -1, run = 0;
            for (int c = 0; c < SIZE; c++) {
                Cell x = cells[r][c];
                int t = (x == null || x.block != 0) ? -1 : x.type;
                if (t >= 0 && t == runType) run++;
                else { runType = t; run = 1; }
                if (run >= 3) return true;
            }
        }
        for (int c = 0; c < SIZE; c++) {
            int runType = -1, run = 0;
            for (int r = 0; r < SIZE; r++) {
                Cell x = cells[r][c];
                int t = (x == null || x.block != 0) ? -1 : x.type;
                if (t >= 0 && t == runType) run++;
                else { runType = t; run = 1; }
                if (run >= 3) return true;
            }
        }
        for (int r = 0; r < SIZE - 1; r++) {
            for (int c = 0; c < SIZE - 1; c++) {
                Cell a = cells[r][c], b = cells[r][c + 1];
                Cell d = cells[r + 1][c], e = cells[r + 1][c + 1];
                if (a == null || b == null || d == null || e == null) continue;
                if (a.block != 0 || b.block != 0 || d.block != 0 || e.block != 0) continue;
                if (a.type == b.type && a.type == d.type && a.type == e.type) return true;
            }
        }
        return false;
    }

    private int countBlocks() {
        int n = 0;
        for (int r = 0; r < SIZE; r++)
            for (int c = 0; c < SIZE; c++)
                if (cells[r][c] != null && cells[r][c].block != 0) n++;
        return n;
    }

    /** Гарантированно проходимый узор: swap (2,2)↔(3,2) собирает тройку в строке 3. */
    private void makeGuaranteedPlayable() {
        int shift = (int) (levelSeed(level) % 6);
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                Cell x = cells[r][c];
                if (x == null) continue;
                x.special = SPEC_NONE;
                x.type = (r + 2 * c + shift) % 6;
            }
        }
        // Освобождаем только область будущего хода, остальные фигуры блоков сохраняем.
        for (int r = 2; r <= 4; r++) {
            for (int c = 1; c <= 3; c++) {
                Cell x = cells[r][c];
                if (x == null) continue;
                x.block = 0;
                x.blockHp = 0;
            }
        }
        // Здесь будет честный ход даже после босс-уровня.
        cells[2][1].type = 0; cells[2][2].type = 0; cells[2][3].type = 1;
        cells[3][1].type = 0; cells[3][2].type = 1; cells[3][3].type = 0;
        cells[4][1].type = 1;
        blocksLeft = countBlocks();
    }

    /** Если после падения ходов не осталось — аккуратно тасуем свободные фишки. */
    private void reshuffleBoard() {
        ArrayList<int[]> free = new ArrayList<>();
        ArrayList<Integer> types = new ArrayList<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                Cell x = cells[r][c];
                if (x == null || x.block != 0) continue;
                free.add(new int[]{r, c});
                types.add(x.type);
            }
        }
        if (free.size() < 3) { makeGuaranteedPlayable(); return; }
        for (int attempt = 0; attempt < 60; attempt++) {
            for (int i = types.size() - 1; i > 0; i--) {
                int j = levelRnd.nextInt(i + 1);
                int tmp = types.get(i);
                types.set(i, types.get(j));
                types.set(j, tmp);
            }
            for (int i = 0; i < free.size(); i++) {
                cells[free.get(i)[0]][free.get(i)[1]].type = types.get(i);
            }
            if (!boardHasMatch() && hasMove()) return;
        }
        makeGuaranteedPlayable();
        say("Поле перетасовано — ходи!");
    }

    private long levelSeed(int lv) { return 10007L * lv + 424242L; }

    /** Блоки уровней: лёд, песок, окаменелости, клетки, чёрный блок и их смесь. */
    /** Фиксированная раскладка уровня: каждый раз одинаковая, с разными фигурами. */
    private void placeBlocks() {
        for (int r = 0; r < SIZE; r++)
            for (int c = 0; c < SIZE; c++)
                if (cells[r][c] != null) { cells[r][c].block = 0; cells[r][c].blockHp = 0; }

        int[] shape = shapeForLevel(level);
        int theme = themeFor(level);
        int placed = 0;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (shape[r * SIZE + c] == 0) continue;
                Cell cell = cells[r][c];
                if (cell == null) continue;
                cell.block = blockTypeFor(theme, level, r, c);
                cell.blockHp = blockHpFor(cell.block);
                placed++;
            }
        }
        blocksLeft = placed;
    }

    private boolean hasMove() {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                Cell a = cells[r][c];
                if (a == null || a.block != 0) continue;
                if (c + 1 < SIZE) {
                    Cell b = cells[r][c + 1];
                    if (b != null && b.block == 0) {
                        swapRefs(r, c, r, c + 1);
                        boolean ok = findMatches() > 0;
                        swapRefs(r, c, r, c + 1);
                        if (ok) return true;
                    }
                }
                if (r + 1 < SIZE) {
                    Cell b = cells[r + 1][c];
                    if (b != null && b.block == 0) {
                        swapRefs(r, c, r + 1, c);
                        boolean ok = findMatches() > 0;
                        swapRefs(r, c, r + 1, c);
                        if (ok) return true;
                    }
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
                int t = (a == null || a.block != 0) ? -1 : a.type;
                int e = c + 1;
                while (e < SIZE && t >= 0 && cells[r][e] != null && cells[r][e].block == 0 && cells[r][e].type == t) e++;
                if (t >= 0 && e - c >= 3) for (int i = c; i < e; i++) marked[r][i] = true;
                c = e;
            }
        }
        for (int c = 0; c < SIZE; c++) {
            int r = 0;
            while (r < SIZE) {
                Cell a = cells[r][c];
                int t = (a == null || a.block != 0) ? -1 : a.type;
                int e = r + 1;
                while (e < SIZE && t >= 0 && cells[e][c] != null && cells[e][c].block == 0 && cells[e][c].type == t) e++;
                if (t >= 0 && e - r >= 3) for (int i = r; i < e; i++) marked[i][c] = true;
                r = e;
            }
        }
        // Квадрат 2x2 из одного цвета — тоже собрание, из него родится бомба.
        for (int r = 0; r < SIZE - 1; r++) {
            for (int c = 0; c < SIZE - 1; c++) {
                Cell a = cells[r][c], b = cells[r][c + 1];
                Cell d = cells[r + 1][c], e = cells[r + 1][c + 1];
                if (a == null || b == null || d == null || e == null) continue;
                if (a.block != 0 || b.block != 0 || d.block != 0 || e.block != 0) continue;
                if (a.type == b.type && a.type == d.type && a.type == e.type) {
                    marked[r][c] = true;
                    marked[r][c + 1] = true;
                    marked[r + 1][c] = true;
                    marked[r + 1][c + 1] = true;
                }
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
                cells[r][c] = new Cell(levelRnd.nextInt(6), c, r - write - 1);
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
            if (seeds < 1) { say("Нет семян! Пройди уровень"); return; }
            seeds = seeds - 1;
            plots[i] = 1;
            plotPlants[i] = randomCode();
            plotWaterAt[i] = now - WATER_COOLDOWN;
            say("Посеяно. Осталось семян: " + seeds);
        } else if (st < 4) {
            long remain = waterRemain(i);
            if (remain > 0) { say("Полив через " + ((remain + 999) / 1000) + " с"); return; }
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

    private void say(String s) { toast = s; toastT = 2200; }

    private void gainAura(int n, String why) {
        if (n <= 0) return;
        aura += n;
        auraFlash = 500;
        save();
        if (why != null && !why.isEmpty()) say("+" + n + " ауры: " + why);
    }

    // ----------бустеры (создание)----------

    private void findSpecCreations() {
        pendingSpecs.clear();
        // Горизонтальные группы длиной >= 4
        for (int r = 0; r < SIZE; r++) {
            int c = 0;
            while (c < SIZE) {
                if (!marked[r][c] || cells[r][c] == null || cells[r][c].block != 0) { c++; continue; }
                int t = cells[r][c].type;
                int e = c + 1;
                while (e < SIZE && marked[r][e] && cells[r][e] != null && cells[r][e].block == 0
                        && cells[r][e].type == t) e++;
                int len = e - c;
                if (len >= 5) queueSpec(r, pickMarkedCol(r, c, e), SPEC_RAINBOW);
                else if (len == 4) queueSpec(r, pickMarkedCol(r, c, e), SPEC_H);
                c = e;
            }
        }
        // Вертикальные группы длиной >= 4
        for (int c = 0; c < SIZE; c++) {
            int r = 0;
            while (r < SIZE) {
                if (!marked[r][c] || cells[r][c] == null || cells[r][c].block != 0) { r++; continue; }
                int t = cells[r][c].type;
                int e = r + 1;
                while (e < SIZE && marked[e][c] && cells[e][c] != null && cells[e][c].block == 0
                        && cells[e][c].type == t) e++;
                int len = e - r;
                if (len >= 5) queueSpec(pickMarkedRow(c, r, e), c, SPEC_RAINBOW);
                else if (len == 4) queueSpec(pickMarkedRow(c, r, e), c, SPEC_V);
                r = e;
            }
        }
        // Квадрат 2x2 любого цвета даёт бомбу. Один квадрат = одна бомба.
        boolean[][] used = new boolean[SIZE][SIZE];
        for (int r = 0; r < SIZE - 1; r++) {
            for (int c = 0; c < SIZE - 1; c++) {
                if (used[r][c] || used[r][c + 1] || used[r + 1][c] || used[r + 1][c + 1]) continue;
                Cell a = cells[r][c], b = cells[r][c + 1], d = cells[r + 1][c], e = cells[r + 1][c + 1];
                if (a == null || b == null || d == null || e == null) continue;
                if (a.block != 0 || b.block != 0 || d.block != 0 || e.block != 0) continue;
                if (!marked[r][c] || !marked[r][c + 1] || !marked[r + 1][c] || !marked[r + 1][c + 1]) continue;
                int t = a.type;
                if (b.type == t && d.type == t && e.type == t) {
                    int pr = r, pc = c;
                    if (sw2r == r || sw2r == r + 1) { pr = sw2r; pc = sw2c; }
                    else if (sw1r == r || sw1r == r + 1) { pr = sw1r; pc = sw1c; }
                    if (pc < c || pc > c + 1 || pr < r || pr > r + 1) { pr = r; pc = c; }
                    queueSpec(pr, pc, SPEC_BOMB);
                    used[r][c] = true; used[r][c + 1] = true;
                    used[r + 1][c] = true; used[r + 1][c + 1] = true;
                }
            }
        }
    }

    private int pickMarkedCol(int r, int c0, int c1) {
        if (sw2r == r && sw2c >= c0 && sw2c < c1) return sw2c;
        if (sw1r == r && sw1c >= c0 && sw1c < c1) return sw1c;
        return c0 + (c1 - c0) / 2;
    }
    private int pickMarkedRow(int c, int r0, int r1) {
        if (sw2c == c && sw2r >= r0 && sw2r < r1) return sw2r;
        if (sw1c == c && sw1r >= r0 && sw1r < r1) return sw1r;
        return r0 + (r1 - r0) / 2;
    }

    private void queueSpec(int r, int c, int spec) {
        if (r < 0 || c < 0 || r >= SIZE || c >= SIZE) return;
        Cell cell = cells[r][c];
        if (cell == null || cell.block != 0) return;
        for (int[] p : pendingSpecs) if (p[0] == r && p[1] == c) { if (spec > p[2]) p[2] = spec; return; }
        pendingSpecs.add(new int[]{r, c, spec});
    }

    private boolean isSpecPending(int r, int c) {
        for (int[] p : pendingSpecs) if (p[0] == r && p[1] == c) return true;
        return false;
    }

    /** Свап двух бустеров/бустера активирует их даже без ряда из трёх. */
    private boolean maybeTriggerSwappedSpecials() {
        Cell a = cells[sw2r][sw2c]; // after swap positions
        Cell b = cells[sw1r][sw1c];
        if (a == null || b == null) return false;
        boolean aSpec = a.block == 0 && a.special != SPEC_NONE;
        boolean bSpec = b.block == 0 && b.special != SPEC_NONE;
        if (!aSpec && !bSpec) return false;
        if (aSpec && bSpec) {
            // Комбо: если есть радуга — очистить весь цвет другого бустера/самый частый.
            if (a.special == SPEC_RAINBOW || b.special == SPEC_RAINBOW) {
                int color = (a.special == SPEC_RAINBOW) ? b.type : a.type;
                rainbowTarget = color;
            }
            marked[sw2r][sw2c] = true;
            marked[sw1r][sw1c] = true;
            return true;
        }
        // Радуга + обычная фишка: убираем все фишки этого цвета.
        if (aSpec && a.special == SPEC_RAINBOW && b.block == 0) { rainbowTarget = b.type; marked[sw2r][sw2c] = true; return true; }
        if (bSpec && b.special == SPEC_RAINBOW && a.block == 0) { rainbowTarget = a.type; marked[sw1r][sw1c] = true; return true; }
        // Обычный бустер — просто активируем.
        if (aSpec) { marked[sw2r][sw2c] = true; return true; }
        if (bSpec) { marked[sw1r][sw1c] = true; return true; }
        return false;
    }

    private void activateSpecial(int r, int c, int spec, int type) {
        burst(BX + c * STRIDE + CELL / 2f, BY + r * STRIDE + CELL / 2f, Sprites.GOLD);
        switch (spec) {
            case SPEC_H:
                for (int cc = 0; cc < SIZE; cc++) markCell(r, cc);
                say("Бустер: ряд!");
                break;
            case SPEC_V:
                for (int rr = 0; rr < SIZE; rr++) markCell(rr, c);
                say("Бустер: колонка!");
                break;
            case SPEC_BOMB:
                for (int rr = r - 1; rr <= r + 1; rr++)
                    for (int cc = c - 1; cc <= c + 1; cc++) markCell(rr, cc);
                markCell(r - 2, c); markCell(r + 2, c);
                markCell(r, c - 2); markCell(r, c + 2);
                say("Бомба из квадрата!");
                break;
            case SPEC_RAINBOW:
                int target = mostCommonType(type);
                for (int rr = 0; rr < SIZE; rr++)
                    for (int cc = 0; cc < SIZE; cc++) {
                        Cell cell = cells[rr][cc];
                        if (cell != null && cell.block == 0 && cell.type == target) markCell(rr, cc);
                    }
                say("Радуга!");
                break;
        }
    }

    private int mostCommonType(int fallback) {
        int[] cnt = new int[6];
        for (int r = 0; r < SIZE; r++)
            for (int c = 0; c < SIZE; c++) {
                Cell cell = cells[r][c];
                if (cell != null && cell.block == 0) cnt[cell.type]++;
            }
        int best = fallback, bestN = -1;
        for (int i = 0; i < 6; i++) if (cnt[i] > bestN) { bestN = cnt[i]; best = i; }
        return best;
    }

    private void markCell(int r, int c) {
        if (r < 0 || c < 0 || r >= SIZE || c >= SIZE) return;
        if (marked[r][c]) return;
        Cell cell = cells[r][c];
        if (cell == null) return;
        marked[r][c] = true;
        // Цепная реакция: попали в бустер — активируем и его.
        if (cell.block == 0 && cell.special != SPEC_NONE) {
            // отметим специальный; фактическая очистка происходит в общем цикле, 
            // но чтобы цепочка сработала сейчас расширим область.
            // Чтобы не рекурсировать бесконечно, marked уже true.
            expandSpecial(r, c, cell.special, cell.type);
        }
    }

    private void expandSpecial(int r, int c, int spec, int type) {
        if (spec == SPEC_H) {
            for (int cc = 0; cc < SIZE; cc++) markCellSimple(r, cc);
        } else if (spec == SPEC_V) {
            for (int rr = 0; rr < SIZE; rr++) markCellSimple(rr, c);
        } else if (spec == SPEC_BOMB) {
            for (int rr = r - 1; rr <= r + 1; rr++)
                for (int cc = c - 1; cc <= c + 1; cc++) markCellSimple(rr, cc);
            markCellSimple(r - 2, c); markCellSimple(r + 2, c);
            markCellSimple(r, c - 2); markCellSimple(r, c + 2);
        } else if (spec == SPEC_RAINBOW) {
            int t = (rainbowTarget >= 0) ? rainbowTarget : mostCommonType(type);
            rainbowTarget = -1;
            for (int rr = 0; rr < SIZE; rr++)
                for (int cc = 0; cc < SIZE; cc++) {
                    Cell cell = cells[rr][cc];
                    if (cell != null && cell.block == 0 && cell.type == t) markCellSimple(rr, cc);
                }
        }
    }

    /** Помечаем без повторного запуска expand (используется внутри expand, цепочка через markCell). */
    private void markCellSimple(int r, int c) {
        if (r < 0 || c < 0 || r >= SIZE || c >= SIZE) return;
        if (marked[r][c]) return;
        Cell cell = cells[r][c];
        if (cell == null) return;
        marked[r][c] = true;
        if (cell.block == 0 && cell.special != SPEC_NONE) {
            expandSpecial(r, c, cell.special, cell.type);
        }
    }

    /** Расширяет marked по цепным бустерам и начисляет ауру за их использование. */
    private int expandMarkedSpecials() {
        int auraGain = 0;
        boolean changed = true;
        boolean[][] counted = new boolean[SIZE][SIZE];
        while (changed) {
            changed = false;
            for (int r = 0; r < SIZE; r++) {
                for (int c = 0; c < SIZE; c++) {
                    if (!marked[r][c] || counted[r][c]) continue;
                    Cell cell = cells[r][c];
                    if (cell == null || cell.block != 0 || cell.special == SPEC_NONE) continue;
                    counted[r][c] = true;
                    auraGain += 1;
                    expandSpecial(r, c, cell.special, cell.type);
                    changed = true;
                }
            }
        }
        return auraGain;
    }

    // ----------команда----------

    private int[] teamCodes() {
        if (teamSaved.isEmpty()) return new int[0];
        String[] parts = teamSaved.split(",");
        ArrayList<Integer> list = new ArrayList<>();
        for (String s : parts) {
            try { list.add(Integer.parseInt(s)); } catch (Exception ignored) {}
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    private boolean isSelected(int code) {
        for (int c : teamCodes()) if (c == code) return true;
        return false;
    }

    private void toggleTeam(int code) {
        ArrayList<Integer> list = new ArrayList<>();
        for (int c : teamCodes()) list.add(c);
        if (list.contains(code)) {
            list.remove(Integer.valueOf(code));
        } else if (list.size() < TEAM_SIZE) {
            list.add(code);
        } else {
            say("В команде не больше 4 растений");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        teamSaved = sb.toString();
        save();
    }

    private float clampTeamScroll(float v) {
        int rows = (collectionCodes().length + 3) / 4;
        float max = Math.max(0f, 200 + rows * 168f - 690f);
        return Math.max(0f, Math.min(max, v));
    }

    // ----------прокачка растений за ауру----------

    private int plantLevel(int code) {
        if (plantLevels.isEmpty()) return 0;
        for (String part : plantLevels.split(",")) {
            String[] kv = part.split(":");
            if (kv.length != 2) continue;
            try {
                if (Integer.parseInt(kv[0]) == code) return Integer.parseInt(kv[1]);
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private void setPlantLevel(int code, int lvl) {
        ArrayList<String> parts = new ArrayList<>();
        boolean found = false;
        if (!plantLevels.isEmpty()) {
            for (String part : plantLevels.split(",")) {
                String[] kv = part.split(":");
                if (kv.length != 2) continue;
                try {
                    if (Integer.parseInt(kv[0]) == code) {
                        found = true;
                        if (lvl > 0) parts.add(code + ":" + lvl);
                        continue;
                    }
                } catch (Exception ignored) {}
                parts.add(part);
            }
        }
        if (!found && lvl > 0) parts.add(code + ":" + lvl);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(parts.get(i));
        }
        plantLevels = sb.toString();
        save();
    }

    private int upgradeCost(int code) {
        return 15 + (plantLevel(code) + 1) * 15 + Sprites.rarityOf(code) * 5;
    }

    private void upgradePlant(int code) {
        int lv = plantLevel(code);
        if (lv >= MAX_PLANT_LEVEL) { say("У этого растения уже максимальный уровень"); return; }
        int cost = upgradeCost(code);
        if (aura < cost) {
            say("Не хватает ауры: нужно " + cost + ", есть " + aura);
            return;
        }
        aura -= cost;
        setPlantLevel(code, lv + 1);
        auraFlash = 500;
        say(Sprites.plantName(code) + " прокачано до ур. " + (lv + 1) + "!");
    }

    private int plantHp(int code) {
        int rar = Sprites.rarityOf(code);
        return 26 + rar * 12 + ((code >> 2) & 7) * 2 + ((code >> 11) & 3) * 3
                + plantLevel(code) * (5 + rar * 2);
    }

    private int plantAtk(int code) {
        int rar = Sprites.rarityOf(code);
        return 6 + rar * 5 + (code & 3) * 2 + ((code >> 9) & 3) * 2 + ((code >> 8) & 1) * 2
                + plantLevel(code) * (2 + rar);
    }

    private int plantPower(int code) {
        return Sprites.rarityOf(code) * 1000 + plantAtk(code) * 10 + plantHp(code);
    }

    private void startBattle(int lv) {
        battleLevel = Math.max(1, Math.min(MAX_ARENA_LEVEL, lv));
        team.clear();
        enemies.clear();
        particles.clear();

        int[] codes = teamCodes();
        if (codes.length == 0) codes = collectionCodes();
        if (codes.length > TEAM_SIZE) {
            int[] cut = new int[TEAM_SIZE];
            System.arraycopy(codes, 0, cut, 0, TEAM_SIZE);
            codes = cut;
        }
        for (int i = 0; i < codes.length; i++) {
            Fighter f = new Fighter(codes[i], false, plantHp(codes[i]), plantAtk(codes[i]));
            f.x = 66 + i * 116f;
            f.y = 558f;
            team.add(f);
        }
        if (team.isEmpty()) {
            say("Сначала вырасти растение и выбрать команду!");
            screen = Screen.TEAM;
            return;
        }

        // Сила врагов подстраивается под команду и плавно растёт на 150 уровнях.
        int avgHp = 0, avgAtk = 0;
        for (Fighter f : team) { avgHp += f.maxHp; avgAtk += f.atk; }
        avgHp /= team.size();
        avgAtk /= team.size();
        int count = 1 + (battleLevel >= 20 ? 1 : 0) + (battleLevel >= 60 ? 1 : 0);
        if (battleLevel >= 120) count = 3;
        float hpMul = 0.70f + battleLevel * 0.018f + (battleLevel / 25) * 0.03f;
        float atkMul = 0.55f + battleLevel * 0.012f;
        for (int i = 0; i < count; i++) {
            int rar = Math.min(3, battleLevel / 35 + (i == count - 1 && battleLevel >= 50 ? 1 : 0));
            int code = rnd.nextInt(1 << 13) | (rar << 13) | (1 << 8);
            int hp = Math.max(14, (int) (avgHp * hpMul)) + rar * 8 + (battleLevel % 10);
            int atk = Math.max(3, (int) (avgAtk * atkMul)) + rar + (battleLevel >= 80 ? 2 : 0);
            if (i == count - 1 && count > 1) { hp = (int) (hp * 1.20f); atk += 2; }
            if (battleLevel % 25 == 0) { hp = (int) (hp * 1.25f); atk += 3; } // босс
            Fighter e = new Fighter(code, true, hp, atk);
            e.x = 240 + (i - (count - 1) / 2f) * 132f;
            e.y = 210f;
            enemies.add(e);
        }
        activeIdx = 0;
        battlePhase = 0;
        enemyTimer = 0;
        lastAuraGain = 0;
        screen = Screen.BATTLE;
        say("Уровень " + battleLevel + ": тапни врага!");
    }

    private RectF enemyRect(Fighter e) {
        return new RectF(e.x - 46, e.y - 54, e.x + 46, e.y + 42);
    }

    private RectF teamRect(Fighter f) {
        return new RectF(f.x - 48, f.y - 54, f.x + 48, f.y + 42);
    }

    private void burst(float x, float y, int color) {
        for (int k = 0; k < 10; k++) {
            particles.add(new Particle(x, y,
                    (rnd.nextFloat() - 0.5f) * 7f,
                    (rnd.nextFloat() - 0.5f) * 6f - 2f, color));
        }
        if (particles.size() > 140) particles.subList(0, particles.size() - 140).clear();
    }

    private void advanceActive() {
        if (team.isEmpty()) return;
        for (int k = 0; k < team.size(); k++) {
            activeIdx = (activeIdx + 1) % team.size();
            if (team.get(activeIdx).alive()) return;
        }
    }

    private boolean allEnemiesDead() {
        for (Fighter e : enemies) if (e.alive()) return false;
        return true;
    }

    private boolean allTeamDead() {
        for (Fighter f : team) if (f.alive()) return false;
        return true;
    }

    private void playerAttack(Fighter target) {
        if (battlePhase != 0 || !target.alive()) return;
        if (!team.get(activeIdx).alive()) advanceActive();
        Fighter a = team.get(activeIdx);
        if (!a.alive()) return;
        int dmg = a.atk + rnd.nextInt(5);
        boolean crit = rnd.nextInt(100) < 15;
        if (crit) dmg *= 2;
        target.hp = Math.max(0, target.hp - dmg);
        target.flash = 220;
        burst(target.x, target.y, crit ? Sprites.GOLD : Sprites.RED);
        say((crit ? "КРИТ! " : "") + "Урон " + dmg + " по врагу");
        if (allEnemiesDead()) {
            winBattle();
        } else {
            battlePhase = 1;
            enemyTimer = 430;
        }
    }

    private void updateEnemyTurn() {
        enemyTimer -= 16;
        if (enemyTimer > 0) return;
        for (Fighter e : enemies) {
            if (!e.alive()) continue;
            ArrayList<Fighter> alive = new ArrayList<>();
            for (Fighter f : team) if (f.alive()) alive.add(f);
            if (alive.isEmpty()) break;
            Fighter victim = alive.get(rnd.nextInt(alive.size()));
            int dmg = e.atk + rnd.nextInt(4);
            victim.hp = Math.max(0, victim.hp - dmg);
            victim.flash = 220;
            burst(victim.x, victim.y, Sprites.PURPLE);
            say("Враг бьёт на " + dmg);
        }
        if (allTeamDead()) {
            battlePhase = 3;
            say("Растения пали... попробуй снова");
        } else {
            advanceActive();
            battlePhase = 0;
        }
    }

    private void winBattle() {
        lastAuraGain = 6 + battleLevel * 3 + (battleLevel % 25 == 0 ? 20 : 0);
        aura += lastAuraGain;
        if (battleLevel + 1 > battleUnlocked) {
            battleUnlocked = Math.min(MAX_ARENA_LEVEL, battleLevel + 1);
        }
        save();
        battlePhase = 2;
        say("+" + lastAuraGain + " ауры!");
    }

    private void tapBattle(float x, float y) {
        if (battlePhase != 0) return;
        for (Fighter e : enemies) {
            if (e.alive() && enemyRect(e).contains(x, y)) {
                playerAttack(e);
                return;
            }
        }
    }

    // ----------ввод----------

    /** Тянем игровое поле на весь экран без полей сверху и снизу. */
    private float scaleX() { return getWidth() / (float) VW; }
    private float scaleY() { return getHeight() / (float) VH; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        float x = e.getX() / scaleX();
        float y = e.getY() / scaleY();

        if (action == MotionEvent.ACTION_DOWN) {
            pressed = findPressed(x, y);
            downY = lastTouchY = y;
            dragging = false;
            dispatchDown(x, y);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if ((screen == Screen.COLLECT && detailCode < 0) || screen == Screen.TEAM) {
                if (Math.abs(y - downY) > 8) dragging = true;
                if (dragging) {
                    if (screen == Screen.TEAM)
                        teamScroll = clampTeamScroll(teamScroll - (y - lastTouchY));
                    else collectScroll = clampScroll(collectScroll - (y - lastTouchY));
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
        int rows = (collectionCodes().length + 3) / 4;
        float max = Math.max(0f, 130 + rows * 168f - 700f);
        return Math.max(0f, Math.min(max, v));
    }

    private RectF findPressed(float x, float y) {
        RectF[] rects;
        switch (screen) {
            case MENU: rects = new RectF[]{bPlay, bArena, bGarden, bCollect, bHelp}; break;
            case LEVELS: rects = new RectF[]{bBackTop, bLvlPrev, bLvlNext}; break;
            case GAME:
                if (phase == Phase.WIN) rects = new RectF[]{bWinNext, bWinGarden, bWinMenu};
                else if (phase == Phase.LOSE) rects = new RectF[]{bGameRetry, bGameBack};
                else rects = new RectF[]{bBackTop, bGameBack, bGameRetry};
                break;
            case GARDEN: rects = new RectF[]{bBackTop, bBackLow, bToCollect}; break;
            case COLLECT:
                if (detailCode >= 0) rects = new RectF[]{bUpgrade, bUpgradeClose};
                else rects = new RectF[]{bBackTop, bBackLow, bScrollUp, bScrollDown};
                break;
            case TEAM: rects = new RectF[]{bBackTop, bTeamUp, bTeamGo, bTeamDown}; break;
            case ARENA_LEVELS: rects = new RectF[]{bBackTop, bBackLow, bArenaTeam, bArenaPrev, bArenaNext}; break;
            case BATTLE:
                if (battlePhase == 2) rects = new RectF[]{bBackTop, bBattleNext, bBattleAgain, bBattleMenu};
                else if (battlePhase == 3) rects = new RectF[]{bBackTop, bBattleAgain, bBattleMenu};
                else rects = new RectF[]{bBackTop};
                break;
            default: rects = new RectF[]{bBackTop, bBackLow}; break;
        }
        for (RectF r : rects) if (r.contains(x, y)) return r;
        return null;
    }

    private void dispatchDown(float x, float y) {
        switch (screen) {
            case MENU:
                if (bPlay.contains(x, y)) { levelPage = Math.max(0, (unlocked - 1) / LEVELS_PER_PAGE); screen = Screen.LEVELS; }
                else if (bArena.contains(x, y)) { screen = Screen.TEAM; teamScroll = 0; }
                else if (bGarden.contains(x, y)) screen = Screen.GARDEN;
                else if (bCollect.contains(x, y)) { screen = Screen.COLLECT; collectScroll = 0; }
                else if (bHelp.contains(x, y)) screen = Screen.HELP;
                break;
            case LEVELS:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                if (bLvlPrev.contains(x, y)) { if (levelPage > 0) levelPage--; break; }
                if (bLvlNext.contains(x, y)) { if (levelPage < levelPageCount() - 1) levelPage++; break; }
                {
                    int start = levelPage * LEVELS_PER_PAGE;
                    int count = Math.min(LEVELS_PER_PAGE, MAX_LEVEL - start);
                    for (int i = 0; i < count; i++) {
                        RectF r = levelRect(i);
                        if (r.contains(x, y)) {
                            int lv = start + i + 1;
                            if (lv <= unlocked) { startLevel(lv); screen = Screen.GAME; }
                            else say("Уровень пока закрыт");
                            break;
                        }
                    }
                }
                break;
            case GAME:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                touchGame(x, y);
                break;
            case GARDEN:
                if (bBackTop.contains(x, y) || bBackLow.contains(x, y)) {
                    screen = Screen.MENU;
                    break;
                }
                if (bToCollect.contains(x, y)) { screen = Screen.COLLECT; collectScroll = 0; break; }
                for (int i = 0; i < 6; i++) {
                    if (plotRect(i).contains(x, y)) { tapPlot(i); break; }
                }
                break;
            case COLLECT:
                if (detailCode >= 0) {
                    if (bUpgradeClose.contains(x, y)) detailCode = -1;
                    else if (bUpgrade.contains(x, y)) upgradePlant(detailCode);
                    break;
                }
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
                            if (idx >= 0 && idx < codes.length) detailCode = codes[idx];
                        }
                    }
                }
                break;
            case TEAM:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                if (bTeamUp.contains(x, y)) {
                    teamScroll = clampTeamScroll(teamScroll - 168);
                    break;
                }
                if (bTeamDown.contains(x, y)) {
                    teamScroll = clampTeamScroll(teamScroll + 168);
                    break;
                }
                if (bTeamGo.contains(x, y)) {
                    if (teamCodes().length == 0) say("Выбери хотя бы одно растение!");
                    else screen = Screen.ARENA_LEVELS;
                    break;
                }
                if (!dragging) {
                    float cy = y + teamScroll;
                    if (cy >= 200) {
                        int row = (int) ((cy - 200) / 168f);
                        int col = (int) ((x - 22) / 114f);
                        if (col >= 0 && col < 4) {
                            int idx = row * 4 + col;
                            int[] codes = collectionCodes();
                            if (idx >= 0 && idx < codes.length) toggleTeam(codes[idx]);
                        }
                    }
                }
                break;
            case ARENA_LEVELS:
                if (bBackTop.contains(x, y) || bBackLow.contains(x, y)) {
                    screen = Screen.MENU;
                    break;
                }
                if (bArenaTeam.contains(x, y)) { screen = Screen.TEAM; teamScroll = 0; break; }
                if (bArenaPrev.contains(x, y)) { if (arenaPage > 0) arenaPage--; break; }
                if (bArenaNext.contains(x, y)) { if (arenaPage < arenaPageCount() - 1) arenaPage++; break; }
                {
                    int start = arenaPage * ARENA_PER_PAGE;
                    int count = Math.min(ARENA_PER_PAGE, MAX_ARENA_LEVEL - start);
                    for (int i = 0; i < count; i++) {
                        RectF r = arenaRect(i);
                        if (r.contains(x, y)) {
                            int lv = start + i + 1;
                            if (lv <= battleUnlocked) startBattle(lv);
                            else say("Арена-уровень пока закрыт");
                            break;
                        }
                    }
                }
                break;
            case BATTLE:
                if (bBackTop.contains(x, y)) { screen = Screen.MENU; break; }
                if (battlePhase == 2 || battlePhase == 3) {
                    if (battlePhase == 2 && bBattleNext.contains(x, y)) {
                        if (battleLevel < MAX_ARENA_LEVEL) startBattle(battleLevel + 1);
                        else screen = Screen.ARENA_LEVELS;
                    } else if (bBattleAgain.contains(x, y)) {
                        startBattle(battleLevel);
                    } else if (bBattleMenu.contains(x, y)) {
                        screen = Screen.MENU;
                    }
                } else {
                    tapBattle(x, y);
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
        Cell tapped = cells[r][c];
        if (tapped == null || tapped.block != 0) {
            selR = selC = -1;
            if (tapped != null) say("Этот блок менять нельзя — собери ряд рядом");
            return;
        }
        if (selR < 0) {
            selR = r; selC = c;
        } else if (selR == r && selC == c) {
            if (tapped.special != SPEC_NONE) {
                activateBoosterAlone(r, c);
                selR = selC = -1;
            } else {
                selR = selC = -1;
            }
        } else if (Math.abs(selR - r) + Math.abs(selC - c) == 1) {
            beginSwap(selR, selC, r, c);
        } else {
            selR = r; selC = c;
        }
    }

    /** Тап по бустеру отдельно — активирует его за ход. */
    private void activateBoosterAlone(int r, int c) {
        Cell cell = cells[r][c];
        if (cell == null || cell.block != 0 || cell.special == SPEC_NONE) return;
        marked = new boolean[SIZE][SIZE];
        marked[r][c] = true;
        moves--;
        combo = 1;
        pendingSpecs.clear();
        spawnForMarked();
        phase = Phase.CLEAR;
        timer = 200;
    }

    // ----------отрисовка----------

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.save();
        c.scale(scaleX(), scaleY());
        drawBg(c);
        switch (screen) {
            case MENU: drawMenu(c); break;
            case LEVELS: drawLevels(c); break;
            case GAME: drawGame(c); break;
            case GARDEN: drawGarden(c); break;
            case COLLECT: drawCollect(c); break;
            case HELP: drawHelp(c); break;
            case ARENA_LEVELS: drawArenaLevels(c); break;
            case TEAM: drawTeam(c); break;
            case BATTLE: drawBattle(c); break;
        }
        for (Particle q : particles) {
            int alpha = Math.max(0, (int) (255 * q.life / q.maxLife));
            p.setStyle(Paint.Style.FILL);
            p.setColor((alpha << 24) | (q.color & 0xFFFFFF));
            c.drawRect(q.x, q.y, q.x + 4, q.y + 4, p);
        }
        if (toastT > 0) drawToast(c);
        c.restore();
    }

    /** Светлый пиксельный лес: небо, солнце, сосны, туман и светлячки. */
    private void drawBg(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        int[] sky = {0xFF1B4A46, 0xFF235A4C, 0xFF2C6A54, 0xFF37765C};
        for (int i = 0; i < 4; i++) {
            p.setColor(sky[i]);
            c.drawRect(0, i * 100, VW, (i + 1) * 100 + 2, p);
        }
        // солнце имягкое свечение
        p.setColor(0x22FFF2B4);
        c.drawCircle(392, 108, 96, p);
        p.setColor(0x33FFF0A8);
        c.drawCircle(392, 108, 62, p);
        p.setColor(0xFFF6E7A8);
        c.drawCircle(392, 108, 34, p);
        p.setColor(0xFFFFF6C8);
        c.drawCircle(392, 108, 24, p);

        // далёкие сосны
        for (int i = 0; i < treeX.length; i++) {
            float x = treeX[i] + 8;
            float h = treeH[i];
            p.setColor(0xFF2B6350);
            c.drawRect(x + 6, 250 - h, x + 12, 268, p);
            for (int layer = 0; layer < 4; layer++) {
                float w = 64 - layer * 11;
                float yy = 250 - h + layer * 15;
                p.setColor(layer % 2 == 0 ? 0xFF2F6D55 : 0xFF34755B);
                c.drawRect(x + 9 - w / 2, yy, x + 9 + w / 2, yy + 20, p);
            }
        }
        // средний ярус
        for (int i = 0; i < 7; i++) {
            float x = i * 78 - 20;
            float h = 120 + (i % 3) * 26;
            p.setColor(0xFF1E4C3C);
            c.drawRect(x + 16, 400 - h, x + 24, 420, p);
            for (int layer = 0; layer < 5; layer++) {
                float w = 84 - layer * 13;
                float yy = 400 - h + layer * 18;
                p.setColor(layer % 2 == 0 ? 0xFF245A45 : 0xFF2A654D);
                c.drawRect(x + 20 - w / 2, yy, x + 20 + w / 2, yy + 22, p);
            }
        }
        // туман
        for (int i = 0; i < 4; i++) {
            float y = 300 + i * 110 + (float) Math.sin(starT * 0.25f + i) * 12;
            p.setColor(i % 2 == 0 ? 0x183F6B56 : 0x12284F48);
            c.drawRect(0, y, VW, y + 44, p);
        }
        // земля и трава
        p.setColor(0xFF1B4234);
        c.drawRect(0, 540, VW, VH, p);
        p.setColor(0xFF25563F);
        c.drawRect(0, 540, VW, 566, p);
        p.setColor(0xFF2E6548);
        for (int x = 0; x < VW; x += 14) {
            int hh = 5 + (x % 3) * 3;
            c.drawRect(x, 540 - hh, x + 3, 542, p);
        }
        // стволы по краям
        p.setColor(0xFF1A3A2C);
        c.drawRect(0, 0, 22, VH, p);
        c.drawRect(VW - 22, 0, VW, VH, p);
        p.setColor(0xFF234A38);
        c.drawRect(0, 0, 6, VH, p);
        c.drawRect(VW - 6, 0, VW, VH, p);

        // светлячки
        for (int i = 0; i < starX.length; i++) {
            float a = 90 + 150 * (0.5f + 0.5f * (float) Math.sin(starT * 1.7f + i));
            p.setColor((((int) a) << 24) | 0xFFF4C8);
            float yy = (starY[i] + starT * (2 + i % 5)) % 620;
            int sz = (i % 9 == 0) ? 4 : 2;
            c.drawRect(starX[i], yy, starX[i] + sz, yy + sz, p);
        }
        for (int i = 0; i < moteX.length; i++) {
            float mx = (moteX[i] + starT * (5 + i % 3) * 4) % (VW + 40) - 20;
            float my = moteY[i] + (float) Math.sin(starT + i) * 14;
            p.setColor(i % 2 == 0 ? 0x44B8FFC4 : 0x44FFE9A8);
            c.drawRect(mx, my, mx + 4, my + 4, p);
        }
        p.setColor(0xFF14271F);
        c.drawRect(0, VH - 24, VW, VH, p);
        p.setColor(0xFF2C6550);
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
        p.setColor(0xB0070B14);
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

        text(c, "АНОМАЛЬНЫЙ", VW / 2f, 72, 34, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "САД", VW / 2f, 110, 42, Sprites.GOLD, Paint.Align.CENTER);
        panel(c, new RectF(186, 124, 294, 152), Sprites.PURPLE);
        text(c, "v" + VERSION, 240, 143, 15, Sprites.CYAN, Paint.Align.CENTER);

        panel(c, new RectF(160, 160, 320, 274), Sprites.PANEL2);
        c.drawBitmap(Sprites.plant(menuPlantCode), null, new RectF(174, 168, 306, 258), p);
        text(c, "ЛЕГЕНДАРНЫЙ ОБРАЗЕЦ", 240, 268, 10, Sprites.GOLD, Paint.Align.CENTER);

        // Полиститус сразу виден целиком и не перекрывается кнопками.
        panel(c, new RectF(36, 284, 444, 360), Sprites.GREEN);
        c.drawBitmap(Sprites.seedIcon, null, new RectF(48, 294, 74, 320), p);
        text(c, "Семян: " + seeds, 84, 314, 17, Sprites.GREEN, Paint.Align.LEFT);
        c.drawBitmap(Sprites.sparkIcon, null, new RectF(196, 294, 222, 320), p);
        text(c, "Аура: " + aura, 232, 314, 17,
                auraFlash > 0 ? Sprites.GOLD : Sprites.PURPLE, Paint.Align.LEFT);
        text(c, "Уровней: " + unlocked + "/" + MAX_LEVEL, 430, 314, 14,
                Sprites.MUTED, Paint.Align.RIGHT);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0B0F1A);
        c.drawRect(50, 328, 430, 346, p);
        p.setColor(Sprites.GREEN);
        c.drawRect(50, 328, 50 + 380f * unlocked / MAX_LEVEL, 346, p);
        p.setColor(0x55FFFFFF);
        c.drawRect(50, 328, 50 + 380f * unlocked / MAX_LEVEL, 331, p);
        for (int i = 1; i < 8; i++) {
            p.setColor(0x880B0F1A);
            c.drawRect(50 + i * 47.5f, 328, 51 + i * 47.5f, 346, p);
        }
        p.setStyle(Paint.Style.FILL);

        button(c, bPlay, "ИГРАТЬ", true, Sprites.GOLD);
        button(c, bArena, "АРЕНА", false, Sprites.PURPLE);
        button(c, bGarden, "ОГОРОД", false, Sprites.GREEN);
        button(c, bCollect, "КОЛЛЕКЦИЯ", false, Sprites.CYAN);
        button(c, bHelp, "КАК ИГРАТЬ", false, Sprites.PANEL2);

        panel(c, new RectF(38, 582, 442, 632), Sprites.PANEL2);
        for (int r = 0; r < 4; r++) {
            c.drawBitmap(Sprites.gems[r], null, new RectF(52 + r * 98, 592, 74 + r * 98, 614), p);
            text(c, Sprites.rarityName(r), 82 + r * 98, 608, 10,
                    Sprites.rarityColor(r), Paint.Align.LEFT);
        }
        text(c, "Пиксельный три-в-ряд • v" + VERSION, VW / 2f, 656, 14,
                Sprites.TEXT, Paint.Align.CENTER);
    }

    // ----------выбор уровней (500)----------
    private int levelPage = 0; // страница по 40 уровней
    private static final int LEVELS_PER_PAGE = 40;
    private final RectF bLvlPrev = new RectF(20, 712, 110, 760);
    private final RectF bLvlNext = new RectF(370, 712, 460, 760);
    private int arenaPage = 0;
    private static final int ARENA_PER_PAGE = 50;
    private final RectF bArenaPrev = new RectF(20, 712, 110, 760);
    private final RectF bArenaNext = new RectF(370, 712, 460, 760);

    private int levelPageCount() { return (MAX_LEVEL + LEVELS_PER_PAGE - 1) / LEVELS_PER_PAGE; }

    private RectF levelRect(int i) {
        int row = i / 8, step = i % 8;
        int col = (row % 2 == 0) ? step : (7 - step);
        float x = 24 + col * 55, y = 148 + row * 92;
        return new RectF(x, y, x + 48, y + 46);
    }

    private void drawChain(Canvas c, int start, int count) {
        for (int i = 0; i < count - 1; i++) {
            RectF a = levelRect(i), b = levelRect(i + 1);
            int la = start + i + 1, lb = start + i + 2;
            float x1 = a.centerX(), y1 = a.centerY();
            float x2 = b.centerX(), y2 = b.centerY();
            boolean lit = lb <= unlocked;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(7);
            p.setColor(0xFF0B0F1A);
            c.drawLine(x1, y1, x2, y2, p);
            p.setStrokeWidth(3);
            p.setColor(lit ? Sprites.GOLD : 0xFF39456B);
            c.drawLine(x1, y1, x2, y2, p);
            float dx = x2 - x1, dy = y2 - y1;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            int links = Math.max(1, (int) (len / 9));
            p.setStrokeWidth(2);
            p.setColor(lit ? 0xFFF6E7A8 : 0xFF232D4B);
            for (int k = 1; k < links; k++) {
                float t = k / (float) links;
                float mx = x1 + dx * t, my = y1 + dy * t;
                float px2 = -dy / len * 4, py2 = dx / len * 4;
                c.drawLine(mx - px2, my - py2, mx + px2, my + py2, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
    }

    private void drawLevels(Canvas c) {
        panel(c, new RectF(20, 18, 460, 116), Sprites.PANEL2);
        text(c, "ВЫБОР УРОВНЯ", VW / 2f, 52, 28, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.seedIcon, null, new RectF(150, 68, 172, 90), p);
        text(c, "× " + seeds, 182, 87, 17, Sprites.GREEN, Paint.Align.LEFT);
        text(c, "1 семя за уровень", 430, 87, 14, Sprites.GOLD, Paint.Align.RIGHT);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        int start = levelPage * LEVELS_PER_PAGE;
        int count = Math.min(LEVELS_PER_PAGE, MAX_LEVEL - start);
        drawChain(c, start, count);
        for (int i = 0; i < count; i++) {
            int lv = start + i + 1;
            RectF r = levelRect(i);
            boolean open = lv <= unlocked;
            boolean current = lv == unlocked;
            int col = current ? Sprites.GOLD : (open ? Sprites.GREEN : Sprites.PANEL2);
            button(c, r, String.valueOf(lv), open, col);
            if (!open) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xB00B0F1A);
                c.drawRoundRect(r, 9, 9, p);
                c.drawBitmap(Sprites.lockIcon, null,
                        new RectF(r.centerX() - 10, r.centerY() - 16,
                                r.centerX() + 10, r.centerY() + 4), p);
                p.setStyle(Paint.Style.FILL);
            } else if (current) {
                c.drawBitmap(Sprites.starIcon, null,
                        new RectF(r.right - 17, r.top + 1, r.right - 3, r.top + 15), p);
            }
            // отметка босса/особых
            if (lv % 25 == 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2);
                p.setColor(Sprites.RED);
                c.drawRoundRect(r, 9, 9, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        int theme = themeFor(Math.min(MAX_LEVEL, Math.max(1, start + 1)));
        text(c, "Мир " + (levelPage + 1) + "/" + levelPageCount() + " · " + THEME_NAMES[theme],
                VW / 2f, 666, 13, Sprites.CYAN, Paint.Align.CENTER);

        button(c, bLvlPrev, "← МИР", levelPage > 0, Sprites.CYAN);
        text(c, (start + 1) + "-" + (start + count) + " из " + MAX_LEVEL, VW / 2f, 742, 15,
                Sprites.TEXT, Paint.Align.CENTER);
        button(c, bLvlNext, "МИР →", levelPage < levelPageCount() - 1, Sprites.CYAN);

        panel(c, new RectF(40, 776, 440, 794), Sprites.PANEL2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Sprites.GREEN);
        c.drawRect(42, 778, 42 + 396f * unlocked / MAX_LEVEL, 792, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawGame(Canvas c) {
        panel(c, new RectF(24, 16, 456, 128), Sprites.PANEL2);
        text(c, "УРОВЕНЬ " + level, 240, 52, 27, Sprites.TEXT, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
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
                    if (cell.block == 0 && cell.special != SPEC_NONE) {
                        drawSpecial(c, x + off, y + off + bob, sz, cell.special);
                    }
                }
                if (cell.block != 0) drawBlock(c, x, y, cell);
            }
        }
        if (blackShotFlash > 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor((Math.min(80, blackShotFlash / 4) << 24) | 0xB44DFF);
            c.drawRect(BX - 10, BY - 10, BX + SIZE * STRIDE - GAP + 10,
                    BY + SIZE * STRIDE - GAP + 10, p);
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
        if (combo > 1 && phase == Phase.CLEAR) {
            text(c, "КОМБО ×" + combo, VW / 2f, 168, 20, Sprites.GOLD, Paint.Align.CENTER);
        }

        button(c, bGameBack, "МЕНЮ", false, Sprites.GOLD);
        button(c, bGameRetry, "ЗАНОВО", false, Sprites.PURPLE);
        text(c, THEME_NAMES[themeFor(level)] + (blocksLeft > 0 ? " · Блоков: " + blocksLeft : ""),
                VW / 2f, 704, 13, Sprites.TEXT, Paint.Align.CENTER);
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

    /** Объёмный значок бустера поверх фишки: свечение, градиенты, анимация. */
    private void drawSpecial(Canvas c, float x, float y, float sz, int spec) {
        float cx = x + sz / 2f, cy = y + sz / 2f;
        float r = sz * 0.5f;
        bp.setAlpha(255);
        bp.setStyle(Paint.Style.FILL);
        bp.setStrokeCap(Paint.Cap.ROUND);

        if (spec == SPEC_H || spec == SPEC_V) {
            boolean horiz = spec == SPEC_H;
            // Мягкое свечение вокруг линии.
            bp.setShader(new RadialGradient(cx, cy, r * 0.1f, cx, cy, r,
                    new int[]{0x66FFFFFF, 0x001A2A44}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.95f, bp);
            // Энергетическая полоса с радужным ядром.
            int[] g = {0xFF7FE8FF, 0xFFFFFFFF, 0xFFFFD34D, 0xFFFFFFFF, 0xFF7FE8FF};
            float[] pos = {0f, 0.2f, 0.5f, 0.8f, 1f};
            bp.setShader(horiz
                    ? new LinearGradient(x, cy, x + sz, cy, g, pos, Shader.TileMode.CLAMP)
                    : new LinearGradient(cx, y, cx, y + sz, g, pos, Shader.TileMode.CLAMP));
            float band = sz * 0.17f;
            if (horiz) c.drawRect(x + sz * 0.05f, cy - band / 2f, x + sz * 0.95f, cy + band / 2f, bp);
            else c.drawRect(cx - band / 2f, y + sz * 0.05f, cx + band / 2f, y + sz * 0.95f, bp);
            bp.setShader(null);
            // Стрелки на обоих концах.
            bp.setColor(0xFFFFFFFF);
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(sz * 0.07f);
            for (int s : new int[]{-1, 1}) {
                float tip = (horiz ? cx : cy) + s * sz * 0.36f;
                if (horiz) {
                    c.drawLine(tip - s * sz * 0.1f, cy - sz * 0.14f, tip, cy, bp);
                    c.drawLine(tip - s * sz * 0.1f, cy + sz * 0.14f, tip, cy, bp);
                } else {
                    c.drawLine(cx - sz * 0.14f, tip - s * sz * 0.1f, cx, tip, bp);
                    c.drawLine(cx + sz * 0.14f, tip - s * sz * 0.1f, cx, tip, bp);
                }
            }
        } else if (spec == SPEC_BOMB) {
            // Тёплое свечение.
            bp.setShader(new RadialGradient(cx, cy, r * 0.2f, cx, cy, r,
                    new int[]{0x66FF9A3C, 0x00FF9A3C}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.95f, bp);
            // Металлический корпус с бликом.
            float br = sz * 0.3f;
            float by = cy + sz * 0.05f;
            bp.setShader(new RadialGradient(cx - br * 0.35f, by - br * 0.35f, br * 0.1f,
                    cx, by, br, new int[]{0xFF7A8799, 0xFF232B3A, 0xFF080B12},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, by, br, bp);
            bp.setShader(null);
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(1.5f);
            bp.setColor(0xFF9AA7BD);
            c.drawCircle(cx, by, br, bp);
            bp.setStyle(Paint.Style.FILL);
            bp.setColor(0x99FFFFFF);
            c.drawCircle(cx - br * 0.35f, by - br * 0.32f, br * 0.18f, bp);
            // Фитиль и пульсирующая искра.
            bp.setStrokeWidth(sz * 0.055f);
            bp.setColor(0xFF8A5A34);
            c.drawLine(cx, by - br, cx + sz * 0.07f, y + sz * 0.1f, bp);
            float spark = 0.5f + 0.5f * (float) Math.sin(starT * 11f);
            float sx = cx + sz * 0.07f, sy = y + sz * 0.1f;
            bp.setShader(new RadialGradient(sx, sy, 0f, sx, sy, sz * (0.1f + 0.06f * spark),
                    new int[]{0xFFFFFFFF, 0xFFFFB03C, 0x00FF6A1E},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(sx, sy, sz * (0.1f + 0.06f * spark), bp);
        } else if (spec == SPEC_RAINBOW) {
            // Вращающаяся радужная воронка.
            int[] rb = {0xFFFF5B5B, 0xFFFFB03C, 0xFFFFE95B, 0xFF5BE88A,
                    0xFF5BC8FF, 0xFFB96BFF, 0xFFFF5B5B};
            bp.setShader(new SweepGradient(cx, cy, rb, null));
            c.drawCircle(cx, cy, r * 0.82f, bp);
            bp.setShader(null);
            // Белая звезда в центре.
            bp.setColor(0xFFFFFFFF);
            c.drawPath(starPath(cx, cy, r * 0.46f, r * 0.19f, 5, starT * 0.8f), bp);
            // Тёмная окантовка для контраста на светлых фишках.
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(2);
            bp.setColor(0x660A0E1A);
            c.drawCircle(cx, cy, r * 0.82f, bp);
        }
        bp.setShader(null);
        bp.setStyle(Paint.Style.FILL);
        bp.setStrokeWidth(1);
    }

    /** Путь звезды с чередующимися внешними и внутренними вершинами. */
    private Path starPath(float cx, float cy, float outer, float inner, int points, double rot) {
        Path path = new Path();
        for (int i = 0; i < points * 2; i++) {
            float rad = (i % 2 == 0) ? outer : inner;
            float a = (float) (rot + i * Math.PI / points - Math.PI / 2);
            float px = cx + (float) Math.cos(a) * rad;
            float py = cy + (float) Math.sin(a) * rad;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        return path;
    }

    /** Пиксельные накладки: лёд, песок, окаменелость, клетка, чёрный блок. */
    private void drawBlock(Canvas c, float x, float y, Cell cell) {
        p.setStyle(Paint.Style.FILL);
        switch (cell.block) {
            case BLOCK_ICE:
                p.setColor(0xAA9FD8F0);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(0x66FFFFFF);
                c.drawRect(x + 4, y + 4, x + CELL - 4, y + 8, p);
                p.setColor(0xCCE8FAFF);
                c.drawRect(x + 9, y + 12, x + 12, y + CELL - 10, p);
                c.drawRect(x + CELL - 13, y + 17, x + CELL - 10, y + CELL - 8, p);
                c.drawRect(x + 18, y + 26, x + 34, y + 30, p);
                break;
            case BLOCK_SAND:
                p.setColor(0xCCB98A54);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(0x88E8C884);
                for (int k = 0; k < 5; k++) {
                    float dx = x + 8 + (k * 11) % (CELL - 16);
                    float dy = y + 10 + (k * 17) % (CELL - 24);
                    c.drawRect(dx, dy, dx + 3, dy + 3, p);
                }
                p.setColor(0xAA8A5A34);
                c.drawRect(x + 2, y + CELL - 8, x + CELL - 2, y + CELL - 2, p);
                break;
            case BLOCK_FOSSIL:
                p.setColor(0xD08B7A5A);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(Sprites.BONE);
                c.drawRect(x + 9, y + 15, x + CELL - 9, y + 21, p);
                c.drawRect(x + 13, y + 10, x + 20, y + 15, p);
                c.drawRect(x + 26, y + 21, x + 33, y + 27, p);
                c.drawRect(x + 16, y + 27, x + 23, y + 33, p);
                break;
            case BLOCK_CAGE:
                p.setColor(0xB0333B5E);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(Sprites.BONE);
                for (int k = 0; k < 4; k++) {
                    float bx = x + 9 + k * 11;
                    c.drawRect(bx, y + 3, bx + 3, y + CELL - 3, p);
                }
                p.setColor(0xFFC9C9D8);
                c.drawRect(x + 2, y + 10, x + CELL - 2, y + 13, p);
                c.drawRect(x + 2, y + CELL - 14, x + CELL - 2, y + CELL - 11, p);
                break;
            case BLOCK_BLACK:
                p.setColor(0xFF05070D);
                c.drawRect(x + 1, y + 1, x + CELL - 1, y + CELL - 1, p);
                p.setColor(0x66B44DFF);
                c.drawRect(x + 4, y + 4, x + CELL - 4, y + CELL - 4, p);
                p.setColor(0xFFD06AFF);
                c.drawRect(x + 10, y + 10, x + CELL - 10, y + CELL - 10, p);
                p.setColor(0xFF05070D);
                c.drawRect(x + 16, y + 16, x + CELL - 16, y + CELL - 16, p);
                p.setColor(Sprites.GOLD);
                c.drawRect(x + 22, y + 22, x + CELL - 22, y + CELL - 22, p);
                break;
            case BLOCK_STONE:
                p.setColor(0xAA6E7788);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(0xFF9AA3B2);
                c.drawRect(x + 6, y + 6, x + CELL - 6, y + 24, p);
                c.drawRect(x + 6, y + 28, x + 22, y + CELL - 6, p);
                p.setColor(0xFF5C6472);
                c.drawRect(x + 26, y + 28, x + CELL - 6, y + CELL - 6, p);
                c.drawRect(x + 30, y + 10, x + 36, y + 16, p);
                break;
            case BLOCK_VINE:
                p.setColor(0xAA2E6B3A);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(Sprites.GREEN);
                for (int k = 0; k < 4; k++) {
                    float vx = x + 8 + k * 10;
                    c.drawRect(vx, y + 6, vx + 4, y + CELL - 6, p);
                    c.drawRect(vx, y + 14 + (k % 2) * 8, vx + 12, y + 18 + (k % 2) * 8, p);
                }
                p.setColor(0xFFB8F58C);
                c.drawRect(x + 12, y + 8, x + 18, y + 13, p);
                c.drawRect(x + 32, y + 28, x + 38, y + 33, p);
                break;
            case BLOCK_BRAMBLE:
                p.setColor(0xAA5E2038);
                c.drawRect(x + 2, y + 2, x + CELL - 2, y + CELL - 2, p);
                p.setColor(Sprites.RED);
                for (int k = 0; k < 3; k++) {
                    float sx = x + 10 + k * 13;
                    c.drawRect(sx, y + 8, sx + 4, y + CELL - 8, p);
                    c.drawRect(sx - 4, y + 12, sx + 8, y + 16, p);
                    c.drawRect(sx - 4, y + CELL - 16, sx + 8, y + CELL - 12, p);
                }
                p.setColor(0xFFFFC2D0);
                c.drawRect(x + 23, y + 22, x + 29, y + 28, p);
                break;
            default:
                break;
        }
        if (cell.block != BLOCK_BLACK && cell.blockHp > 1) {
            p.setColor(0xDD0B0F1A);
            c.drawRoundRect(new RectF(x + CELL - 24, y + CELL - 22,
                    x + CELL - 2, y + CELL - 2), 5, 5, p);
            text(c, String.valueOf(cell.blockHp), x + CELL - 13, y + CELL - 7, 13,
                    Sprites.GOLD, Paint.Align.CENTER);
        }
        p.setStyle(Paint.Style.FILL);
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
        text(c, "Выращенные растения сражаются в АРЕНЕ", VW / 2f, 631, 12,
                Sprites.PURPLE, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
        button(c, bToCollect, "КОЛЛЕКЦИЯ", false, Sprites.CYAN);
    }

    private void drawCollect(Canvas c) {
        panel(c, new RectF(20, 16, 460, 116), Sprites.CYAN);
        text(c, "КОЛЛЕКЦИЯ", VW / 2f, 58, 30, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "Аура: " + aura, 442, 56, 15,
                auraFlash > 0 ? Sprites.GOLD : Sprites.PURPLE, Paint.Align.RIGHT);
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
                    Sprites.TEXT, Paint.Align.CENTER);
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
            int lv = plantLevel(codes[i]);
            if (lv > 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Sprites.GOLD);
                c.drawRoundRect(new RectF(x + 80, y + 6, x + 102, y + 26), 4, 4, p);
                text(c, "+" + lv, x + 91, y + 22, 11, Sprites.INK, Paint.Align.CENTER);
                p.setStyle(Paint.Style.FILL);
            }
            text(c, Sprites.rarityName(rar), x + 53, y + 104, 11, rc, Paint.Align.CENTER);
            String nm = Sprites.plantName(codes[i]);
            if (nm.length() > 13) nm = nm.substring(0, 13);
            text(c, nm, x + 53, y + 124, 10, Sprites.TEXT, Paint.Align.CENTER);
            text(c, "Атк " + plantAtk(codes[i]), x + 53, y + 145, 10,
                    Sprites.GOLD, Paint.Align.CENTER);
        }
        c.restore();

        int rows = (codes.length + 3) / 4;
        float max = Math.max(0f, 130 + rows * 168f - 700f);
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
        text(c, "Тапни растение — прокачка за ауру", VW / 2f, 674, 12,
                Sprites.PURPLE, Paint.Align.CENTER);
        text(c, "Всего: " + codes.length + "  •  v" + VERSION, VW / 2f, 694, 13,
                Sprites.TEXT, Paint.Align.CENTER);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
        button(c, bScrollUp, "↑", false, Sprites.CYAN);
        button(c, bScrollDown, "↓", false, Sprites.CYAN);
        if (detailCode >= 0) drawUpgradePanel(c);
    }

    /** Окно прокачки растения: аура меняется на постоянный бонус атаки и здоровья. */
    private void drawUpgradePanel(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCC05070F);
        c.drawRect(0, 0, VW, VH, p);
        int code = detailCode;
        int rar = Sprites.rarityOf(code);
        int lv = plantLevel(code);
        panel(c, new RectF(36, 210, 444, 690), Sprites.rarityColor(rar));
        text(c, Sprites.rarityName(rar), VW / 2f, 246, 14, Sprites.rarityColor(rar), Paint.Align.CENTER);
        text(c, Sprites.plantName(code), VW / 2f, 276, 24, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.plant(code), null, new RectF(178, 292, 302, 416), p);
        text(c, "Уровень " + lv + " / " + MAX_PLANT_LEVEL, VW / 2f, 442, 18,
                Sprites.GOLD, Paint.Align.CENTER);
        for (int i = 0; i < MAX_PLANT_LEVEL; i++) {
            float bx = 84 + i * 31;
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < lv ? Sprites.GOLD : 0xFF39456B);
            c.drawRect(bx, 458, bx + 24, 468, p);
        }
        p.setStyle(Paint.Style.FILL);
        text(c, "Атака " + plantAtk(code) + "   •   Здоровье " + plantHp(code),
                VW / 2f, 494, 15, Sprites.TEXT, Paint.Align.CENTER);
        int cost = upgradeCost(code);
        if (lv < MAX_PLANT_LEVEL) {
            text(c, "Аура: " + aura + " · Прокачка: " + cost, VW / 2f, 522, 14,
                    aura >= cost ? Sprites.GREEN : Sprites.RED, Paint.Align.CENTER);
            text(c, "+HP " + (5 + rar * 2) + " · +Атк " + (2 + rar) + " за уровень",
                    VW / 2f, 544, 12, Sprites.MUTED, Paint.Align.CENTER);
        } else {
            text(c, "Максимальный уровень!", VW / 2f, 530, 17,
                    Sprites.GOLD, Paint.Align.CENTER);
        }
        button(c, bUpgrade, lv < MAX_PLANT_LEVEL
                        ? "ПРОКАЧАТЬ · " + cost + " АУРЫ" : "МАКС УРОВЕНЬ",
                lv < MAX_PLANT_LEVEL && aura >= cost, Sprites.PURPLE);
        button(c, bUpgradeClose, "ЗАКРЫТЬ", false, Sprites.GOLD);
        p.setStyle(Paint.Style.FILL);
    }

    /** Выбор команды из коллекции — до четырёх растений перед ареной. */
    private void drawTeam(Canvas c) {
        panel(c, new RectF(20, 16, 460, 116), Sprites.GOLD);
        text(c, "ВЫБОР КОМАНДЫ", VW / 2f, 54, 27, Sprites.TEXT, Paint.Align.CENTER);
        text(c, "До 4 растений для арены", VW / 2f, 84, 13, Sprites.MUTED, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        int[] sel = teamCodes();
        for (int i = 0; i < TEAM_SIZE; i++) {
            RectF slot = new RectF(24 + i * 114, 122, 24 + i * 114 + 100, 188);
            panel(c, slot, i < sel.length
                    ? Sprites.rarityColor(Sprites.rarityOf(sel[i])) : Sprites.PANEL2);
            if (i < sel.length) {
                c.drawBitmap(Sprites.plant(sel[i]), null,
                        new RectF(slot.left + 22, slot.top + 2, slot.right - 22, slot.bottom - 6), p);
                text(c, String.valueOf(i + 1), slot.left + 11, slot.top + 16, 12,
                        Sprites.GOLD, Paint.Align.LEFT);
            } else {
                text(c, "?", slot.centerX(), slot.centerY() + 9, 26,
                        Sprites.MUTED, Paint.Align.CENTER);
            }
        }
        text(c, "В команде: " + sel.length + "/" + TEAM_SIZE, VW / 2f, 196, 11,
                Sprites.GOLD, Paint.Align.CENTER);

        c.save();
        c.clipRect(10, 202, 470, 690);
        c.translate(0, -teamScroll);
        int[] codes = collectionCodes();
        if (codes.length == 0) {
            text(c, "Коллекция пуста", VW / 2f, 360, 24, Sprites.MUTED, Paint.Align.CENTER);
            text(c, "Вырасти растения в огороде", VW / 2f, 400, 15,
                    Sprites.TEXT, Paint.Align.CENTER);
        }
        for (int i = 0; i < codes.length; i++) {
            int col = i % 4, row = i / 4;
            float x = 22 + col * 114, y = 200 + row * 168;
            int rar = Sprites.rarityOf(codes[i]);
            int rc = Sprites.rarityColor(rar);
            boolean on = isSelected(codes[i]);
            panel(c, new RectF(x, y, x + 106, y + 150), on ? Sprites.GOLD : rc);
            c.drawBitmap(Sprites.plant(codes[i]), null,
                    new RectF(x + 14, y + 6, x + 92, y + 80), p);
            c.drawBitmap(Sprites.gems[rar], null, new RectF(x + 6, y + 6, x + 26, y + 26), p);
            text(c, Sprites.rarityName(rar), x + 53, y + 100, 11, rc, Paint.Align.CENTER);
            String nm = Sprites.plantName(codes[i]);
            if (nm.length() > 13) nm = nm.substring(0, 13);
            text(c, nm, x + 53, y + 120, 10, Sprites.TEXT, Paint.Align.CENTER);
            text(c, "Атк " + plantAtk(codes[i]) + " · HP " + plantHp(codes[i])
                            + (plantLevel(codes[i]) > 0 ? " · +" + plantLevel(codes[i]) : ""),
                    x + 53, y + 141, 9, Sprites.GOLD, Paint.Align.CENTER);
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Sprites.GOLD);
                c.drawRoundRect(new RectF(x + 78, y + 4, x + 102, y + 26), 5, 5, p);
                text(c, "OK", x + 90, y + 22, 10, Sprites.INK, Paint.Align.CENTER);
                p.setStyle(Paint.Style.FILL);
            }
        }
        c.restore();

        button(c, bTeamUp, "↑", false, Sprites.CYAN);
        button(c, bTeamGo, "К БОЯМ", true, Sprites.PURPLE);
        button(c, bTeamDown, "↓", false, Sprites.CYAN);
    }

    private RectF arenaRect(int i) {
        int col = i % 5, row = i / 5;
        float x = 24 + col * 88, y = 152 + row * 84;
        return new RectF(x, y, x + 74, y + 60);
    }

    private int arenaPageCount() { return (MAX_ARENA_LEVEL + ARENA_PER_PAGE - 1) / ARENA_PER_PAGE; }

    private void drawArenaLevels(Canvas c) {
        panel(c, new RectF(20, 18, 460, 124), Sprites.PURPLE);
        text(c, "АРЕНА АУРЫ", VW / 2f, 56, 28, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.sparkIcon, null, new RectF(118, 72, 142, 96), p);
        text(c, "Аура: " + aura, 150, 92, 17,
                auraFlash > 0 ? Sprites.GOLD : Sprites.PURPLE, Paint.Align.LEFT);
        text(c, "150 уровней", 430, 92, 13, Sprites.MUTED, Paint.Align.RIGHT);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        int start = arenaPage * ARENA_PER_PAGE;
        int count = Math.min(ARENA_PER_PAGE, MAX_ARENA_LEVEL - start);
        for (int i = 0; i < count; i++) {
            int lv = start + i + 1;
            RectF r = arenaRect(i);
            boolean open = lv <= battleUnlocked;
            boolean current = lv == battleUnlocked;
            int col = current ? Sprites.GOLD : (open ? Sprites.PURPLE : Sprites.PANEL2);
            button(c, r, String.valueOf(lv), open, col);
            if (!open) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xB00B0F1A);
                c.drawRoundRect(r, 9, 9, p);
                c.drawBitmap(Sprites.lockIcon, null,
                        new RectF(r.centerX() - 10, r.centerY() - 16,
                                r.centerX() + 10, r.centerY() + 4), p);
                p.setStyle(Paint.Style.FILL);
            } else if (current) {
                c.drawBitmap(Sprites.starIcon, null,
                        new RectF(r.right - 18, r.top + 2, r.right - 4, r.top + 16), p);
            }
            if (lv % 10 == 0) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(Sprites.RED);
                c.drawRoundRect(r, 9, 9, p); p.setStyle(Paint.Style.FILL);
            }
        }

        text(c, "Выбери команду до 4 растений · враги растут с уровнем",
                VW / 2f, 656, 12, Sprites.TEXT, Paint.Align.CENTER);
        button(c, bArenaPrev, "←", arenaPage > 0, Sprites.CYAN);
        text(c, (start + 1) + "-" + (start + count) + " из " + MAX_ARENA_LEVEL, VW / 2f, 742, 15,
                Sprites.TEXT, Paint.Align.CENTER);
        button(c, bArenaNext, "→", arenaPage < arenaPageCount() - 1, Sprites.CYAN);

        button(c, bArenaTeam, "КОМАНДА", false, Sprites.CYAN);
        button(c, bBackLow, "МЕНЮ", false, Sprites.GOLD);
    }

    private void hpBar(Canvas c, Fighter f, float x, float y, float w) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0B0F1A);
        c.drawRect(x, y, x + w, y + 12, p);
        int col = f.hp * 100 / f.maxHp > 50 ? Sprites.GREEN
                : (f.hp * 100 / f.maxHp > 25 ? Sprites.GOLD : Sprites.RED);
        p.setColor(col);
        c.drawRect(x, y, x + w * f.hp / f.maxHp, y + 12, p);
        p.setColor(0x55FFFFFF);
        c.drawRect(x, y, x + w * f.hp / f.maxHp, y + 3, p);
        p.setStyle(Paint.Style.FILL);
        text(c, f.hp + "/" + f.maxHp, x + w / 2f, y + 11, 11, Sprites.TEXT, Paint.Align.CENTER);
    }

    private void drawBattle(Canvas c) {
        panel(c, new RectF(20, 16, 460, 124), Sprites.PURPLE);
        text(c, "АРЕНА · УРОВЕНЬ " + battleLevel, 240, 50, 24, Sprites.TEXT, Paint.Align.CENTER);
        c.drawBitmap(Sprites.sparkIcon, null, new RectF(186, 70, 210, 94), p);
        text(c, "Аура: " + aura, 218, 90, 17,
                auraFlash > 0 ? Sprites.GOLD : Sprites.PURPLE, Paint.Align.LEFT);
        button(c, bBackTop, "←", false, Sprites.GOLD);

        for (Fighter e : enemies) {
            RectF r = enemyRect(e);
            int rar = Sprites.rarityOf(e.code);
            panel(c, new RectF(r.left - 6, r.top - 6, r.right + 6, r.bottom + 18),
                    e.alive() ? Sprites.rarityColor(rar) : Sprites.PANEL2);
            if (e.alive()) {
                float bob = 2f * (float) Math.sin(starT * 2.4f + e.x);
                c.drawBitmap(Sprites.plant(e.code), null,
                        new RectF(r.left + 4, r.top + bob, r.right - 4, r.bottom + bob), p);
            } else {
                text(c, "ПАЛ", r.centerX(), r.centerY(), 18, Sprites.MUTED, Paint.Align.CENTER);
            }
            if (e.flash > 0) {
                p.setColor(0x77FFFFFF);
                c.drawRect(r.left, r.top, r.right, r.bottom, p);
            }
            text(c, "Враг " + Sprites.rarityName(rar), r.centerX(), r.bottom + 10, 10,
                    Sprites.rarityColor(rar), Paint.Align.CENTER);
            hpBar(c, e, r.left, r.bottom + 20, r.width());
        }

        String hint = battlePhase == 1 ? "ХОД ПРОТИВНИКА..." :
                (battlePhase == 0 ? "Тапни врага — атакует активное растение" : "");
        text(c, hint, VW / 2f, 456, 14,
                battlePhase == 1 ? Sprites.RED : Sprites.GOLD, Paint.Align.CENTER);

        for (int i = 0; i < team.size(); i++) {
            Fighter f = team.get(i);
            RectF r = teamRect(f);
            int rar = Sprites.rarityOf(f.code);
            panel(c, new RectF(r.left - 6, r.top - 6, r.right + 6, r.bottom + 18),
                    i == activeIdx && battlePhase != 2 ? Sprites.GOLD : Sprites.rarityColor(rar));
            if (f.alive()) {
                c.drawBitmap(Sprites.plant(f.code), null,
                        new RectF(r.left + 4, r.top, r.right - 4, r.bottom), p);
            } else {
                text(c, "ПАЛ", r.centerX(), r.centerY(), 18, Sprites.MUTED, Paint.Align.CENTER);
            }
            if (f.flash > 0) {
                p.setColor(0x66FF5B7F);
                c.drawRect(r.left, r.top, r.right, r.bottom, p);
            }
            if (i == activeIdx && battlePhase != 2) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3);
                p.setColor(Sprites.GOLD);
                c.drawRoundRect(new RectF(r.left - 6, r.top - 6, r.right + 6, r.bottom + 18), 10, 10, p);
                p.setStyle(Paint.Style.FILL);
                p.setStrokeWidth(1);
            }
            hpBar(c, f, r.left, r.bottom + 20, r.width());
            String nm = Sprites.plantName(f.code);
            if (nm.length() > 12) nm = nm.substring(0, 12);
            text(c, nm, r.centerX(), r.bottom + 40, 10, Sprites.rarityColor(rar), Paint.Align.CENTER);
        }

        if (battlePhase == 2 || battlePhase == 3) {
            p.setColor(0xE0070B14);
            c.drawRect(0, 0, VW, VH, p);
            boolean win = battlePhase == 2;
            panel(c, new RectF(40, 240, 440, 610), win ? Sprites.GOLD : Sprites.RED);
            text(c, win ? "ПОБЕДА!" : "ПОРАЖЕНИЕ", VW / 2f, 308, 32,
                    win ? Sprites.GREEN : Sprites.RED, Paint.Align.CENTER);
            c.drawBitmap(Sprites.sparkIcon, null, new RectF(214, 328, 250, 364), p);
            text(c, win ? "+" + lastAuraGain + " ауры" : "Аура не начислена",
                    VW / 2f, 396, 21, win ? Sprites.GOLD : Sprites.MUTED, Paint.Align.CENTER);
            text(c, "Аура всего: " + aura, VW / 2f, 432, 16,
                    Sprites.PURPLE, Paint.Align.CENTER);
            if (win) {
                text(c, battleLevel < MAX_ARENA_LEVEL
                                ? "Открыт уровень " + (battleLevel + 1) : "Все уровни пройдены!",
                        VW / 2f, 462, 13, Sprites.CYAN, Paint.Align.CENTER);
                button(c, bBattleNext, "ДАЛЬШЕ", true, Sprites.GOLD);
                button(c, bBattleAgain, "ЕЩЁ РАЗ", false, Sprites.PURPLE);
            } else {
                button(c, bBattleAgain, "ЕЩЁ РАЗ", true, Sprites.GOLD);
            }
            button(c, bBattleMenu, "В МЕНЮ", false, Sprites.PANEL2);
        }
    }

    private void drawHelp(Canvas c) {
        panel(c, new RectF(20, 16, 460, 104), Sprites.PURPLE);
        text(c, "КАК ИГРАТЬ", VW / 2f, 64, 28, Sprites.TEXT, Paint.Align.CENTER);
        button(c, bBackTop, "←", false, Sprites.GOLD);
        String[] lines = {
                "1. Собирай 3+ в ряд. 4 в ряд =",
                "   бустер-линия, 5 = радуга,",
                "   квадрат 2x2 = бомба.",
                "   Тапни бустер, чтобы включить.",
                "",
                "2. За бустеры даётся аура.",
                "   Аура прокачивает растения",
                "   в коллекции (нажми на растение).",
                "",
                "3. 500 фиксированных уровней:",
                "   каждый раз одинаковая фигура",
                "   из камней, льда, песка и др.",
                "",
                "4. Огород: семя → полив 3 раза",
                "   (1 мин). Редкости: обычная,",
                "   редкая, эпическая, легендарная.",
                "",
                "5. Арена: 150 уровней, враги",
                "   усиливаются. Команда до 4.",
                "",
                "6. Блоки (удары рядом 3 в ряд):",
                "   лёд/клетка 1, песок/заросли 2,",
                "   окаменелость/колючки 3, камень 4.",
                "   Чёрный блок стреляет по клетке."
        };
        int y = 122;
        for (String l : lines) {
            boolean numbered = l.length() > 1 && l.charAt(1) == '.';
            text(c, l, 32, y, 16, numbered ? Sprites.GOLD : Sprites.TEXT, Paint.Align.LEFT);
            y += 23;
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
