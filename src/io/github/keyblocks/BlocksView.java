package io.github.keyblocks;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.View;

/**
 * Весь экран — один View. Неизменная часть игрового экрана (фон, пустые клетки, рамка стакана)
 * рисуется один раз в Bitmap RGB_565 и пересоздаётся только при смене размера или палитры.
 *
 *   слева:  стакан Game.COLS × Game.ROWS (на 240×320 — клетки по 14 px)
 *   справа: следующая фигура, запас, очки, уровень, линии
 *   внизу:  бар софт-клавиш «левая · OK · правая»
 */
final class BlocksView extends View {
    static final int MENU = 0, RECORDS = 1, PLAY = 2, PAUSE = 3, DYING = 4, OVER = 5;

    static final String[] PALETTE_NAMES = {"Цвет", "ЖК", "Янтарь", "Ч/Б", "Цвет Key*"};
    private static final int[] MONO_BG = {0, 0xFFAEBF8E, 0xFF1C1408, 0xFFC9CCC5};
    private static final int[] MONO_INK = {0, 0xFF1E2A14, 0xFFFFB33C, 0xFF15171A};
    /** Цвета фигур 1..7 для палитры «Цвет». */
    private static final int[] COLORS = {0, 0xFF26C6B4, 0xFFF06292, 0xFFFFB33C, 0xFF4FC3F7, 0xFF9CCC65, 0xFFAB7DF6, 0xFFFF7043};

    /** «БЛОКИ» шрифтом 5×7. */
    private static final String[] TITLE = {
            "11111" + "10000" + "10000" + "11110" + "10001" + "10001" + "11110",
            "00111" + "01001" + "01001" + "01001" + "01001" + "01001" + "10001",
            "01110" + "10001" + "10001" + "10001" + "10001" + "10001" + "01110",
            "10001" + "10010" + "10100" + "11000" + "10100" + "10010" + "10001",
            "10001" + "10001" + "10011" + "10101" + "11001" + "10001" + "10001",
    };

    // ---- состояние, которое ведёт BlocksActivity ----
    Game game;
    int state = MENU;
    String[] items = new String[0], values = new String[0];
    int sel;
    int level = 1;
    boolean ghost = true, newRecord;
    final int[] best = new int[10];
    /** Сколько рядов снизу уже залито при проигрыше. */
    int overFill;

    private boolean mono;
    private int bg, ink, shadow, empty, accent, dead;
    private final int[] pieceColor = new int[8];
    private Bitmap backdrop;
    private final float d, sp;
    private int w, h, m, softH, frame, inset, cell, bx, by, bw, bh, panelL, panelW;

    private final Paint fill = new Paint(); // без сглаживания: клетки должны быть резкими
    private final Paint stroke = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    BlocksView(Context c) {
        super(c);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        d = dm.density;
        sp = dm.scaledDensity;
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        stroke.setStyle(Paint.Style.STROKE);
        setPalette(0, 3);
    }

    /** @param keySeed индекс ThemeColors.SEEDS для палитры «Цвет Key*». */
    void setPalette(int idx, int keySeed) {
        mono = idx != 0;
        if (idx == 0) {
            bg = 0xFF15171C;
            ink = 0xFFE4E6EC;
            empty = 0xFF20232B;
            shadow = 0x66000000;
            accent = COLORS[Game.T];
            dead = 0xFF6B7080;
            System.arraycopy(COLORS, 0, pieceColor, 0, 8);
        } else {
            if (idx < MONO_BG.length) {
                bg = MONO_BG[idx];
                ink = MONO_INK[idx];
            } else {
                double hue = ThemeColors.toLch(ThemeColors.SEEDS[keySeed])[2];
                bg = ThemeColors.tone(hue, 18, 82);
                ink = ThemeColors.tone(hue, 36, 14);
            }
            empty = ThemeColors.withAlpha(ink, 0x16);
            shadow = ThemeColors.withAlpha(ink, 0x3C);
            accent = ink;
            dead = ink;
            for (int i = 0; i < 8; i++) pieceColor[i] = ink;
        }
        dropBackdrop();
        invalidate();
    }

    private void dropBackdrop() {
        if (backdrop != null) backdrop.recycle();
        backdrop = null;
    }

    void release() {
        dropBackdrop();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        m = Math.max(2, Math.round(3 * d));
        softH = Math.round(Math.max(26 * d, 15 * sp * 1.6f));
        frame = Math.max(2, Math.round(2 * d));
        inset = frame + Math.max(1, Math.round(2 * d));
        int availH = h - softH - 2 * m - 2 * inset;
        int minPanel = Math.round(70 * d);
        int availW = w - 3 * m - 2 * inset - minPanel;
        cell = Math.max(4, Math.min(availH / Game.ROWS, availW / Game.COLS));
        bw = cell * Game.COLS;
        bh = cell * Game.ROWS;
        bx = m + inset;
        by = m + inset + (availH - bh) / 2;
        panelL = bx + bw + inset + m;
        panelW = w - m - panelL;
        dropBackdrop();
    }

    // ---------------- примитивы ----------------

    /** Прямоугольник; в монохроме — с тенью на подложке ЖК. */
    private void lit(Canvas c, int l, int t, int r, int b, int color) {
        if (mono) {
            fill.setColor(shadow);
            c.drawRect(l + 1, t + 1, r + 1, b + 1, fill);
        }
        fill.setColor(color);
        c.drawRect(l, t, r, b, fill);
    }

    /** Блок «брик-гейм»: рамка, зазор и квадрат в центре. size — шаг сетки (блок на 1 px меньше). */
    private void block(Canvas c, int l, int t, int size, int color) {
        int s = size - 1;
        lit(c, l, t, l + s, t + s, color);
        if (s < 5) return;
        int k = Math.max(1, s / 6);
        fill.setColor(bg);
        c.drawRect(l + k, t + k, l + s - k, t + s - k, fill);
        fill.setColor(color);
        c.drawRect(l + k + 1, t + k + 1, l + s - k - 1, t + s - k - 1, fill);
    }

    /** Тень фигуры — только контур. */
    private void outline(Canvas c, int l, int t, int size, int color) {
        int s = size - 1;
        float sw = Math.max(1, s / 7);
        stroke.setStrokeWidth(sw);
        stroke.setColor(mono ? shadow : ThemeColors.withAlpha(color, 0x70));
        c.drawRect(l + sw / 2, t + sw / 2, l + s - sw / 2, t + s - sw / 2, stroke);
    }

    private void glyph(Canvas c, String bits, int cols, int x, int y, int p, int color) {
        int s = Math.max(1, p - 1);
        for (int i = 0; i < bits.length(); i++) {
            if (bits.charAt(i) != '1') continue;
            int gx = x + (i % cols) * p, gy = y + (i / cols) * p;
            lit(c, gx, gy, gx + s, gy + s, color);
        }
    }

    /** Число крупным шрифтом, ужимается до ширины maxW. @return высота строки. */
    private int number(Canvas c, int value, int x, int y, int maxW) {
        String num = String.valueOf(value);
        text.setTextSize(19 * sp);
        float tw = text.measureText(num);
        if (tw > maxW) text.setTextSize(text.getTextSize() * maxW / tw);
        text.setColor(accent);
        text.setTextAlign(Paint.Align.LEFT);
        float ts = text.getTextSize();
        c.drawText(num, x, y + ts * 0.78f, text);
        return Math.round(ts * 0.9f);
    }

    private void frameBox(Canvas c, int l, int t, int r, int b) {
        lit(c, l, t, r, t + frame, ink);
        lit(c, l, b - frame, r, b, ink);
        lit(c, l, t, l + frame, b, ink);
        lit(c, r - frame, t, r, b, ink);
    }

    private void buildBackdrop() {
        backdrop = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(backdrop);
        c.drawColor(bg);
        fill.setColor(empty);
        int s = cell - 1;
        for (int y = 0; y < Game.ROWS; y++) {
            for (int x = 0; x < Game.COLS; x++) {
                int l = bx + x * cell, t = by + y * cell;
                c.drawRect(l, t, l + s, t + s, fill);
            }
        }
        frameBox(c, bx - inset, by - inset, bx + bw - 1 + inset, by + bh - 1 + inset);
        softLine(c);
    }

    private void softLine(Canvas c) {
        fill.setColor(ink);
        int sy = h - softH;
        c.drawRect(m, sy, w - m, sy + 1, fill);
    }

    // ---------------- отрисовка ----------------

    @Override
    protected void onDraw(Canvas c) {
        if (w == 0 || h == 0) return;
        if (state == MENU || state == RECORDS) {
            c.drawColor(bg);
            softLine(c);
            if (state == MENU) {
                drawTitle(c);
                drawMenu(c);
            } else {
                drawRecords(c);
            }
        } else {
            if (backdrop == null) buildBackdrop();
            c.drawBitmap(backdrop, 0, 0, null);
            drawBoard(c);
            drawPanel(c);
            if (state == PAUSE) {
                drawBox(c, "ПАУЗА", "OK — дальше");
            } else if (state == OVER && game != null) {
                drawBox(c, "КОНЕЦ ИГРЫ", "Очки " + game.score,
                        newRecord ? "Новый рекорд!" : "Рекорд " + best[game.startLevel]);
            }
        }
        drawSoft(c);
    }

    private void drawBoard(Canvas c) {
        Game g = game;
        if (g == null) return;
        boolean flash = g.clearing && ((g.clearMs / 90) & 1) == 0;
        for (int y = 0; y < Game.ROWS; y++) {
            boolean filled = state == DYING || state == OVER ? y >= Game.ROWS - overFill : false;
            boolean full = g.clearing && g.fullRow[y];
            if (full && !flash) continue; // мигание сгорающего ряда
            for (int x = 0; x < Game.COLS; x++) {
                int v = g.board[y * Game.COLS + x];
                int col;
                if (filled) col = dead;
                else if (full) col = ink;
                else if (v != 0) col = pieceColor[v];
                else continue;
                block(c, bx + x * cell, by + y * cell, cell, col);
            }
        }
        if (g.cur == 0 || state == DYING || state == OVER) return;
        int[] s = Game.SHAPES[g.cur][g.rot];
        int col = pieceColor[g.cur];
        if (ghost) {
            int gy = g.ghostY();
            if (gy != g.py) {
                for (int k = 0; k < 4; k++) {
                    int cy = gy + s[2 * k + 1];
                    if (cy >= 0) outline(c, bx + (g.px + s[2 * k]) * cell, by + cy * cell, cell, col);
                }
            }
        }
        for (int k = 0; k < 4; k++) {
            int cy = g.py + s[2 * k + 1];
            if (cy >= 0) block(c, bx + (g.px + s[2 * k]) * cell, by + cy * cell, cell, col);
        }
    }

    /** Фигура в повороте 0 по центру полосы шириной panelW и высотой 2 клетки sc. */
    private void preview(Canvas c, int type, int top, int sc, boolean dim) {
        if (type == 0) return;
        int[] s = Game.SHAPES[type][0];
        int minX = 9, maxX = -1, minY = 9, maxY = -1;
        for (int k = 0; k < 4; k++) {
            minX = Math.min(minX, s[2 * k]);
            maxX = Math.max(maxX, s[2 * k]);
            minY = Math.min(minY, s[2 * k + 1]);
            maxY = Math.max(maxY, s[2 * k + 1]);
        }
        int pw = (maxX - minX + 1) * sc, ph = (maxY - minY + 1) * sc;
        int x0 = panelL + (panelW - pw) / 2, y0 = top + (2 * sc - ph) / 2;
        int col = dim ? (mono ? shadow : ThemeColors.withAlpha(pieceColor[type], 0x60)) : pieceColor[type];
        for (int k = 0; k < 4; k++) {
            block(c, x0 + (s[2 * k] - minX) * sc, y0 + (s[2 * k + 1] - minY) * sc, sc, col);
        }
    }

    private void drawPanel(Canvas c) {
        Game g = game;
        if (g == null) return;
        text.setTextSize(14 * sp);
        text.setColor(ink);
        text.setTextAlign(Paint.Align.LEFT);
        float ts = text.getTextSize();
        int sc = Math.max(4, Math.min(Math.round(cell * 0.75f), panelW / 4));
        int gap = Math.max(4, cell / 2);
        int y = by;

        c.drawText("СЛЕД.", panelL, y + ts * 0.8f, text);
        y += Math.round(ts * 1.2f);
        preview(c, g.next, y, sc, false);
        y += 2 * sc + gap;

        c.drawText("ЗАПАС *", panelL, y + ts * 0.8f, text);
        y += Math.round(ts * 1.2f);
        preview(c, g.hold, y, sc, g.holdUsed);
        y += 2 * sc + gap;

        String[] labels = {"ОЧКИ", "УРОВЕНЬ", "ЛИНИИ"};
        int[] vals = {g.score, g.level, g.lines};
        for (int i = 0; i < 3; i++) {
            text.setTextSize(14 * sp);
            text.setColor(ink);
            c.drawText(labels[i], panelL, y + ts * 0.8f, text);
            y += Math.round(ts * 1.2f);
            y += number(c, vals[i], panelL, y, panelW) + gap;
        }
    }

    private void drawSoft(Canvas c) {
        String l = "", mid = "", r = "";
        switch (state) {
            case MENU:
                l = game != null && !game.over ? "Игра" : "";
                mid = "Выбор";
                r = "К играм";
                break;
            case RECORDS:
                r = "Назад";
                break;
            case PLAY:
                l = "Меню"; mid = "Поворот"; r = "Пауза";
                break;
            case PAUSE:
                l = "Меню"; mid = "Дальше"; r = "Назад";
                break;
            case OVER:
                l = "Меню"; mid = "Ещё"; r = "Назад";
                break;
        }
        text.setTextSize(15 * sp);
        text.setColor(ink);
        float base = h - softH + (softH + text.getTextSize() * 0.7f) / 2f;
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(l, m, base, text);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(mid, w / 2f, base, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(r, w - m, base, text);
    }

    private int titlePixel() {
        return Math.max(2, Math.min(5, (w - 2 * m - 4 * cell) / 29));
    }

    private int titleTop() {
        return m + cell;
    }

    private void drawTitle(Canvas c) {
        int p = titlePixel();
        int x = (w - 29 * p) / 2, y = titleTop();
        for (int i = 0; i < TITLE.length; i++) {
            glyph(c, TITLE[i], 5, x, y, p, pieceColor[i + 1]);
            x += 6 * p;
        }
    }

    private void drawMenu(Canvas c) {
        text.setTextSize(16 * sp);
        int top = titleTop() + 7 * titlePixel() + cell;
        int bottom = h - softH - m;
        int rowH = Math.round(text.getTextSize() * 1.9f);
        if (items.length > 0) rowH = Math.min(rowH, (bottom - top) / items.length);
        int l = m + cell / 2, r = w - m - cell / 2;
        for (int i = 0; i < items.length; i++) {
            int t = top + i * rowH;
            boolean on = i == sel;
            if (on) lit(c, l, t, r, t + rowH - 2, accent);
            text.setColor(on ? bg : ink);
            float base = t + (rowH - 2) / 2f + text.getTextSize() * 0.36f;
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(items[i], l + 4 * d, base, text);
            if (values[i] != null) {
                text.setTextAlign(Paint.Align.RIGHT);
                c.drawText(values[i], r - 4 * d, base, text);
            }
        }
    }

    private void drawRecords(Canvas c) {
        text.setTextSize(17 * sp);
        text.setColor(ink);
        text.setTextAlign(Paint.Align.CENTER);
        int t = m + cell;
        c.drawText("РЕКОРДЫ", w / 2f, t + text.getTextSize(), text);
        t += Math.round(text.getTextSize() * 1.8f);
        text.setTextSize(15 * sp);
        int bottom = h - softH - m;
        // Шрифт зависит от системного масштаба: строки ужимаются, чтобы все 9 влезли.
        int rowH = Math.min(Math.round(text.getTextSize() * 1.75f), (bottom - t) / 9);
        if (rowH < text.getTextSize() * 1.25f) text.setTextSize(rowH / 1.25f);
        int l = m + cell / 2, r = w - m - cell / 2;
        for (int lv = 1; lv <= 9; lv++) {
            boolean on = lv == level;
            if (on) lit(c, l, t, r, t + rowH - 2, accent);
            text.setColor(on ? bg : ink);
            float base = t + (rowH - 2) / 2f + text.getTextSize() * 0.36f;
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText("Уровень " + lv, l + 4 * d, base, text);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText(best[lv] > 0 ? String.valueOf(best[lv]) : "—", r - 4 * d, base, text);
            t += rowH;
        }
    }

    /** Окошко по центру экрана: первая строка — заголовок. */
    private void drawBox(Canvas c, String... lines) {
        text.setTextSize(16 * sp);
        int lh = Math.round(text.getTextSize() * 1.7f);
        int bw2 = w - 2 * m - 2 * cell, bh2 = lines.length * lh + 2 * cell;
        int l = (w - bw2) / 2, t = by + (bh - bh2) / 2;
        fill.setColor(bg);
        c.drawRect(l, t, l + bw2, t + bh2, fill);
        frameBox(c, l, t, l + bw2, t + bh2);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(ink);
        for (int i = 0; i < lines.length; i++) {
            text.setTextSize((i == 0 ? 18 : 15) * sp);
            float base = t + cell + i * lh + lh / 2f + text.getTextSize() * 0.36f;
            c.drawText(lines[i], w / 2f, base, text);
        }
    }
}
