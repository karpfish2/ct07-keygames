package io.github.keyblocks;

import java.util.Random;

/**
 * Логика «падающих блоков» без отрисовки и без Android: стакан COLS×ROWS, 7 фигур из 4 клеток.
 * Время двигает {@link #update(int)} (вызывается активити каждые ~20 мс): гравитация, автоповтор сдвига,
 * задержка фиксации и анимация сгорания рядов. Клетки выше стакана (y &lt; 0) пусты, но стены есть и там.
 */
final class Game {
    static final int COLS = 10, ROWS = 20, MAX_LEVEL = 15;
    /** Типы фигур 1..7 (0 — пусто). */
    static final int I = 1, O = 2, T = 3, S = 4, Z = 5, J = 6, L = 7;
    static final int LEFT = -1, RIGHT = 1;

    static final int DAS = 170, ARR = 50, SOFT_MS = 40, LOCK_MS = 500, LOCK_RESETS = 15, CLEAR_MS = 360;
    /** Время падения на клетку по уровням 1..15, мс. */
    private static final int[] GRAVITY = {800, 717, 633, 550, 467, 383, 300, 217, 150, 117, 100, 83, 70, 60, 50};
    private static final int[] LINE_SCORE = {0, 100, 300, 500, 800};

    /** Размер «коробки» фигуры и её клетки в повороте 0 (x,y парами). */
    private static final int[] BOX = {0, 4, 2, 3, 3, 3, 3, 3};
    private static final int[][] BASE = {
            null,
            {0, 1, 1, 1, 2, 1, 3, 1}, // I
            {0, 0, 1, 0, 0, 1, 1, 1}, // O
            {1, 0, 0, 1, 1, 1, 2, 1}, // T
            {1, 0, 2, 0, 0, 1, 1, 1}, // S
            {0, 0, 1, 0, 1, 1, 2, 1}, // Z
            {0, 0, 0, 1, 1, 1, 2, 1}, // J
            {2, 0, 0, 1, 1, 1, 2, 1}, // L
    };
    /** SHAPES[тип][поворот] — 4 клетки x,y внутри коробки. */
    static final int[][][] SHAPES = new int[8][4][];
    /** Сдвиги при повороте у стены/блоков: сначала на месте, потом вбок, потом ещё и вверх. */
    private static final int[] KICK_X = {0, -1, 1, -2, 2, 0, -1, 1};
    private static final int[] KICK_Y = {0, 0, 0, 0, 0, -1, -1, -1};

    static {
        for (int t = 1; t <= 7; t++) {
            int n = BOX[t];
            int[] s = BASE[t];
            for (int r = 0; r < 4; r++) {
                SHAPES[t][r] = s;
                int[] nx = new int[8];
                for (int k = 0; k < 4; k++) { // по часовой: (x,y) -> (n-1-y, x)
                    nx[2 * k] = n - 1 - s[2 * k + 1];
                    nx[2 * k + 1] = s[2 * k];
                }
                s = nx;
            }
        }
    }

    final int startLevel;
    final byte[] board = new byte[COLS * ROWS];
    int cur, rot, px, py, next, hold;
    boolean holdUsed, over;
    int score, lines, level;

    /** Сгорание: полные ряды (флаги) и сколько мс уже идёт анимация. */
    final boolean[] fullRow = new boolean[ROWS];
    boolean clearing;
    int clearMs;

    private final int[] bag = new int[7];
    private int bagPos = 7;
    private final Random rnd = new Random();

    private int heldDir, dasMs, fallMs, lockMs, lockResets;
    private boolean dasCharged, softHeld;

    Game(int startLevel) {
        this.startLevel = clamp(startLevel, 1, 9);
        level = this.startLevel;
    }

    void start() {
        next = fromBag();
        spawn(fromBag());
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------------- фигуры и стакан ----------------

    private int fromBag() {
        if (bagPos >= 7) { // «мешок»: все 7 фигур в случайном порядке
            for (int i = 0; i < 7; i++) bag[i] = i + 1;
            for (int i = 6; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = bag[i]; bag[i] = bag[j]; bag[j] = t;
            }
            bagPos = 0;
        }
        return bag[bagPos++];
    }

    int cellAt(int x, int y) {
        return y < 0 ? 0 : board[y * COLS + x];
    }

    boolean fits(int type, int r, int x, int y) {
        int[] s = SHAPES[type][r];
        for (int k = 0; k < 4; k++) {
            int cx = x + s[2 * k], cy = y + s[2 * k + 1];
            if (cx < 0 || cx >= COLS || cy >= ROWS) return false;
            if (cy >= 0 && board[cy * COLS + cx] != 0) return false;
        }
        return true;
    }

    private void spawn(int type) {
        cur = type;
        rot = 0;
        px = (COLS - BOX[type]) / 2;
        py = type == I ? -1 : 0;
        fallMs = lockMs = lockResets = 0;
        if (!fits(cur, rot, px, py)) {
            over = true;
            cur = 0;
        }
    }

    /** Строка, на которую упадёт фигура (для тени и жёсткого сброса). */
    int ghostY() {
        int y = py;
        while (fits(cur, rot, px, y + 1)) y++;
        return y;
    }

    private boolean grounded() {
        return !fits(cur, rot, px, py + 1);
    }

    private boolean active() {
        return !over && !clearing && cur != 0;
    }

    /** Удачный сдвиг/поворот на земле отодвигает фиксацию (не бесконечно). */
    private void movedOnGround() {
        if (grounded() && lockResets < LOCK_RESETS) {
            lockResets++;
            lockMs = 0;
        }
    }

    boolean shift(int dx) {
        if (!active() || !fits(cur, rot, px + dx, py)) return false;
        px += dx;
        movedOnGround();
        return true;
    }

    /** @param dir 1 — по часовой, -1 — против. */
    boolean rotate(int dir) {
        if (!active() || cur == O) return false;
        int r = (rot + dir + 4) & 3;
        for (int k = 0; k < KICK_X.length; k++) {
            int dx = dir > 0 ? KICK_X[k] : -KICK_X[k];
            if (fits(cur, r, px + dx, py + KICK_Y[k])) {
                rot = r;
                px += dx;
                py += KICK_Y[k];
                movedOnGround();
                return true;
            }
        }
        return false;
    }

    boolean hardDrop() {
        if (!active()) return false;
        int y = ghostY();
        score += 2 * (y - py);
        py = y;
        lock();
        return true;
    }

    boolean holdPiece() {
        if (!active() || holdUsed) return false;
        int t = hold;
        hold = cur;
        spawn(t != 0 ? t : takeNext());
        holdUsed = true;
        return true;
    }

    private int takeNext() {
        int t = next;
        next = fromBag();
        return t;
    }

    private void lock() {
        int[] s = SHAPES[cur][rot];
        boolean above = false;
        for (int k = 0; k < 4; k++) {
            int cx = px + s[2 * k], cy = py + s[2 * k + 1];
            if (cy < 0) above = true;
            else board[cy * COLS + cx] = (byte) cur;
        }
        cur = 0;
        holdUsed = false;
        if (above) { // фигура застыла выше стакана
            over = true;
            return;
        }
        int n = 0;
        for (int y = 0; y < ROWS; y++) {
            boolean full = true;
            for (int x = 0; x < COLS && full; x++) full = board[y * COLS + x] != 0;
            fullRow[y] = full;
            if (full) n++;
        }
        if (n > 0) {
            score += LINE_SCORE[n] * level;
            lines += n;
            level = Math.min(MAX_LEVEL, startLevel + lines / 10);
            clearing = true;
            clearMs = 0;
        } else {
            spawn(takeNext());
        }
    }

    /** Завершает анимацию сгорания: убирает ряды и выпускает следующую фигуру. */
    void settle() {
        if (!clearing) return;
        int dst = ROWS - 1;
        for (int y = ROWS - 1; y >= 0; y--) {
            if (fullRow[y]) continue;
            if (dst != y) System.arraycopy(board, y * COLS, board, dst * COLS, COLS);
            dst--;
        }
        for (; dst >= 0; dst--) for (int x = 0; x < COLS; x++) board[dst * COLS + x] = 0;
        for (int y = 0; y < ROWS; y++) fullRow[y] = false;
        clearing = false;
        spawn(takeNext());
    }

    int gravity() {
        return GRAVITY[clamp(level, 1, MAX_LEVEL) - 1];
    }

    // ---------------- ввод и время ----------------

    /** Нажата клавиша сдвига: сразу шаг, при удержании — автоповтор. */
    boolean pressShift(int dir) {
        heldDir = dir;
        dasMs = 0;
        dasCharged = false;
        return shift(dir);
    }

    void releaseShift(int dir) {
        if (heldDir == dir) heldDir = 0;
    }

    boolean pressSoft() {
        softHeld = true;
        if (active() && fits(cur, rot, px, py + 1)) {
            py++;
            score++;
            fallMs = lockMs = 0;
            return true;
        }
        return false;
    }

    void releaseSoft() {
        softHeld = false;
    }

    void releaseAll() {
        heldDir = 0;
        softHeld = false;
    }

    /** Продвигает время на dt мс. @return надо ли перерисовать. */
    boolean update(int dt) {
        if (over) return false;
        if (clearing) {
            clearMs += dt;
            if (clearMs >= CLEAR_MS) settle();
            return true;
        }
        if (cur == 0) return false;
        boolean dirty = false;
        if (heldDir != 0) {
            dasMs += dt;
            if (!dasCharged && dasMs >= DAS) {
                dasCharged = true;
                dasMs -= DAS;
                dirty |= shift(heldDir);
            }
            while (dasCharged && dasMs >= ARR) {
                dasMs -= ARR;
                if (shift(heldDir)) dirty = true;
                else { dasMs = 0; break; }
            }
        }
        int g = softHeld ? Math.min(SOFT_MS, gravity()) : gravity();
        if (!grounded()) {
            lockMs = 0;
            fallMs += dt;
            while (fallMs >= g && !grounded()) {
                fallMs -= g;
                py++;
                if (softHeld) score++;
                dirty = true;
            }
            if (grounded()) fallMs = 0;
        } else {
            fallMs = 0;
            lockMs += dt;
            if (lockMs >= LOCK_MS) {
                lock();
                dirty = true;
            }
        }
        return dirty;
    }

    // ---------------- сохранение (игра переживает сворачивание и убийство процесса) ----------------

    String save() {
        settle();
        StringBuilder sb = new StringBuilder(260);
        sb.append("1,").append(startLevel).append(',').append(level).append(',').append(score).append(',')
                .append(lines).append(',').append(cur).append(',').append(rot).append(',').append(px).append(',')
                .append(py).append(',').append(next).append(',').append(hold).append(',').append(holdUsed ? 1 : 0)
                .append(',').append(bagPos).append(',');
        for (int b : bag) sb.append(b);
        sb.append(',');
        for (byte b : board) sb.append((char) ('0' + b));
        return sb.toString();
    }

    static Game load(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            String[] p = s.split(",");
            if (p.length != 15 || !"1".equals(p[0])) return null;
            Game g = new Game(Integer.parseInt(p[1]));
            g.level = clamp(Integer.parseInt(p[2]), g.startLevel, MAX_LEVEL);
            g.score = Math.max(0, Integer.parseInt(p[3]));
            g.lines = Math.max(0, Integer.parseInt(p[4]));
            g.cur = Integer.parseInt(p[5]);
            g.rot = Integer.parseInt(p[6]) & 3;
            g.px = Integer.parseInt(p[7]);
            g.py = Integer.parseInt(p[8]);
            g.next = Integer.parseInt(p[9]);
            g.hold = Integer.parseInt(p[10]);
            g.holdUsed = "1".equals(p[11]);
            g.bagPos = clamp(Integer.parseInt(p[12]), 0, 7);
            if (p[13].length() != 7 || p[14].length() != COLS * ROWS) return null;
            for (int i = 0; i < 7; i++) {
                g.bag[i] = p[13].charAt(i) - '0';
                if (g.bag[i] < 1 || g.bag[i] > 7) g.bagPos = 7; // испорченный мешок — новый
            }
            for (int i = 0; i < COLS * ROWS; i++) {
                int c = p[14].charAt(i) - '0';
                if (c < 0 || c > 7) return null;
                g.board[i] = (byte) c;
            }
            if (g.next < 1 || g.next > 7) g.next = g.fromBag();
            if (g.hold < 0 || g.hold > 7) g.hold = 0;
            if (g.cur < 1 || g.cur > 7 || !g.fits(g.cur, g.rot, g.px, g.py)) g.spawn(g.takeNext());
            return g.over ? null : g;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
