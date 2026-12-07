package io.github.key2048;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.View;

/** Весь экран рисует один View: поле 4×4, счёт, меню и подписи софт-клавиш. */
final class Game2048View extends View {
    static final int MENU = 0, PLAY = 1, WIN = 2, OVER = 3, HELP = 4;
    static final String[] PALETTE_NAMES = {"Цвет", "ЖК", "Янтарь", "Ч/Б", "Цвет Key*"};
    private static final int MOVE_MS = 90, ANIMATION_MS = 140;

    Game game;
    int state = PLAY, best, sel;
    String[] items = new String[0], values = new String[0];
    boolean animating, newRecord;
    long animationStart;

    private final float d, sp;
    private int w, h, m, softH, headerH, board, gap, cell, bx, by;
    private int bg, boardColor, emptyColor, ink, accent, scoreBg, scoreInk;
    private int palette, keySeed;
    private double keyHue;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    Game2048View(Context context) {
        super(context);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        d = dm.density;
        sp = dm.scaledDensity;
        stroke.setStyle(Paint.Style.STROKE);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        setPalette(0, 4);
    }

    void setPalette(int index, int seed) {
        palette = index;
        keySeed = seed;
        keyHue = ThemeColors.toLch(ThemeColors.SEEDS[seed])[2];
        if (index == 0) {
            bg = 0xFFFAF8EF;
            boardColor = 0xFFBBADA0;
            emptyColor = 0xFFCDC1B4;
            ink = 0xFF776E65;
            accent = 0xFFEDC22E;
            scoreBg = boardColor;
            scoreInk = 0xFFFAF8EF;
        } else if (index < 4) {
            if (index == 1) {
                bg = 0xFFAEBF8E;
                ink = 0xFF1E2A14;
            } else if (index == 2) {
                bg = 0xFF1C1408;
                ink = 0xFFFFB33C;
            } else {
                bg = 0xFFC9CCC5;
                ink = 0xFF15171A;
            }
            boardColor = ThemeColors.withAlpha(ink, 0x38);
            emptyColor = ThemeColors.withAlpha(ink, 0x1C);
            accent = ink;
            scoreBg = boardColor;
            scoreInk = ink;
        } else {
            bg = ThemeColors.tone(keyHue, 4, 98);
            boardColor = ThemeColors.tone(keyHue, 12, 86);
            emptyColor = ThemeColors.tone(keyHue, 8, 92);
            ink = ThemeColors.tone(keyHue, 8, 16);
            accent = ThemeColors.tone(keyHue, 60, 45);
            scoreBg = ThemeColors.tone(keyHue, 16, 90);
            scoreInk = ThemeColors.tone(keyHue, 20, 20);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        m = Math.max(3, Math.round(5 * d));
        softH = Math.round(Math.max(24 * d, 15 * sp * 1.6f));
        headerH = Math.round(48 * d);
        gap = Math.max(2, Math.round(4 * d));
        int availableH = h - softH - headerH - 3 * m;
        int maxBoard = Math.min(w - 2 * m, availableH);
        cell = Math.max(8, (maxBoard - 5 * gap) / Game.SIZE);
        board = cell * Game.SIZE + gap * (Game.SIZE + 1);
        bx = (w - board) / 2;
        by = headerH + m + Math.max(0, (availableH - board) / 2);
    }

    // ---------------- цвета и примитивы ----------------

    private static int exponent(int value) {
        int e = 0;
        while (value > 1) { value >>= 1; e++; }
        return e;
    }

    private int tileColor(int value) {
        if (palette >= 1 && palette <= 3) return ink;
        int e = exponent(value);
        if (palette == 4) {
            float light = Math.max(24, 92 - e * 6);
            float chroma = Math.max(20, 76 - e * 3);
            return ThemeColors.tone(keyHue, chroma, light);
        }
        switch (e) {
            case 1: return 0xFFEEE4DA;
            case 2: return 0xFFEDE0C8;
            case 3: return 0xFFF2B179;
            case 4: return 0xFFF59563;
            case 5: return 0xFFF67C5F;
            case 6: return 0xFFF65E3B;
            case 7: return 0xFFEDCF72;
            case 8: return 0xFFEDCC61;
            case 9: return 0xFFEDC850;
            case 10: return 0xFFEDC53F;
            case 11: return 0xFFEDC22E;
            default: return 0xFF3C3A32;
        }
    }

    private int tileInk(int value) {
        if (palette >= 1 && palette <= 3) return bg;
        if (palette == 4) return exponent(value) <= 3 ? ink : 0xFFFFFFFF;
        return value <= 4 ? 0xFF776E65 : 0xFFF9F6F2;
    }

    private void roundRect(Canvas c, float l, float t, float r, float b, float radius, int color) {
        fill.setColor(color);
        rect.set(l, t, r, b);
        c.drawRoundRect(rect, radius, radius, fill);
    }

    private void cellCenter(int index, float[] out) {
        int row = index / Game.SIZE, col = index % Game.SIZE;
        out[0] = bx + gap + col * (cell + gap) + cell / 2f;
        out[1] = by + gap + row * (cell + gap) + cell / 2f;
    }

    private final float[] point = new float[2];

    private void tileAt(Canvas c, float cx, float cy, float size, int value, float scale) {
        float s = size * scale;
        float radius = Math.max(2 * d, size * 0.09f) * scale;
        roundRect(c, cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f, radius, tileColor(value));
        String label = String.valueOf(value);
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(s * 0.43f);
        float maxWidth = s * 0.80f;
        float measured = text.measureText(label);
        if (measured > maxWidth && measured > 0) text.setTextSize(text.getTextSize() * maxWidth / measured);
        text.setColor(tileInk(value));
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, text);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    }

    private void centered(Canvas c, String value, float x, float baseline, float size, int color) {
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(size);
        text.setColor(color);
        c.drawText(value, x, baseline, text);
    }

    // ---------------- игровое поле ----------------

    private void drawGame(Canvas c) {
        c.drawColor(bg);
        drawHeader(c);
        roundRect(c, bx, by, bx + board, by + board, Math.max(3, gap), boardColor);
        for (int i = 0; i < Game.CELLS; i++) {
            cellCenter(i, point);
            tileAtEmpty(c, point[0], point[1]);
        }
        if (game == null) return;

        if (animating && game.motionCount > 0) {
            long elapsed = Math.max(0, SystemClock.uptimeMillis() - animationStart);
            if (elapsed < MOVE_MS) {
                float t = elapsed / (float) MOVE_MS;
                t = t * t * (3 - 2 * t);
                drawMotions(c, t);
            } else {
                float pop = Math.min(1f, (elapsed - MOVE_MS) / (float) (ANIMATION_MS - MOVE_MS));
                drawSettled(c, pop, true);
            }
        } else {
            drawSettled(c, 1f, false);
        }
        if (state == WIN) {
            overlay(c, "ЕСТЬ 2048!", "Очки " + game.score, "Можно играть дальше");
        } else if (state == OVER) {
            overlay(c, "ХОДОВ НЕТ", "Очки " + game.score,
                    newRecord ? "Новый рекорд!" : "Рекорд " + best);
        }
    }

    private void tileAtEmpty(Canvas c, float cx, float cy) {
        float radius = Math.max(2 * d, cell * 0.09f);
        roundRect(c, cx - cell / 2f, cy - cell / 2f, cx + cell / 2f, cy + cell / 2f,
                radius, emptyColor);
    }

    private void drawMotions(Canvas c, float progress) {
        float[] from = new float[2], to = new float[2];
        for (int i = 0; i < game.motionCount; i++) {
            cellCenter(game.motionFrom[i], from);
            cellCenter(game.motionTo[i], to);
            float x = from[0] + (to[0] - from[0]) * progress;
            float y = from[1] + (to[1] - from[1]) * progress;
            tileAt(c, x, y, cell, game.motionValue[i], 1f);
        }
    }

    private void drawSettled(Canvas c, float pop, boolean animateNew) {
        for (int i = 0; i < Game.CELLS; i++) {
            int value = game.cells[i];
            if (value == 0) continue;
            float scale = 1f;
            if (animateNew && i == game.spawnIndex) {
                scale = Math.max(0.15f, pop);
            } else if (animateNew && (game.mergedMask & (1 << i)) != 0) {
                scale = 1f + 0.14f * (float) Math.sin(Math.PI * pop);
            }
            cellCenter(i, point);
            tileAt(c, point[0], point[1], cell, value, scale);
        }
    }

    private void drawHeader(Canvas c) {
        float titleSize = 29 * sp;
        text.setTextSize(titleSize);
        text.setColor(ink);
        text.setTextAlign(Paint.Align.LEFT);
        float titleWidth = text.measureText("2048");
        float titleY = m + titleSize * 0.88f;
        c.drawText("2048", m, titleY, text);

        float left = Math.max(m + titleWidth + 5 * d, w * 0.40f);
        float boxGap = Math.max(2, 3 * d);
        float boxW = (w - m - left - boxGap) / 2f;
        float boxH = headerH - 2 * m;
        scoreBox(c, left, m, boxW, boxH, "СЧЁТ", game != null ? game.score : 0);
        scoreBox(c, left + boxW + boxGap, m, boxW, boxH, "РЕКОРД", best);
    }

    private void scoreBox(Canvas c, float left, float top, float width, float height,
                          String label, int value) {
        roundRect(c, left, top, left + width, top + height, 3 * d, scoreBg);
        centered(c, label, left + width / 2f, top + height * 0.38f, 11 * sp, scoreInk);
        String number = String.valueOf(value);
        float size = 17 * sp;
        text.setTextSize(size);
        float max = width - 5 * d;
        float measured = text.measureText(number);
        if (measured > max && measured > 0) size *= max / measured;
        centered(c, number, left + width / 2f, top + height * 0.83f, size, scoreInk);
    }

    private void overlay(Canvas c, String title, String line1, String line2) {
        float width = board - 3 * gap;
        float height = 94 * sp;
        float left = (w - width) / 2f;
        float top = by + (board - height) / 2f;
        roundRect(c, left, top, left + width, top + height, 5 * d, bg);
        stroke.setColor(ink);
        stroke.setStrokeWidth(Math.max(1, 1.5f * d));
        rect.set(left, top, left + width, top + height);
        c.drawRoundRect(rect, 5 * d, 5 * d, stroke);
        centered(c, title, w / 2f, top + height * 0.30f, 20 * sp, ink);
        centered(c, line1, w / 2f, top + height * 0.57f, 16 * sp, ink);
        centered(c, line2, w / 2f, top + height * 0.79f, 14 * sp, ink);
    }

    // ---------------- меню и помощь ----------------

    private void drawMenu(Canvas c) {
        c.drawColor(bg);
        centered(c, "2048", w / 2f, m + 39 * sp, 42 * sp, ink);
        centered(c, "соедини одинаковые", w / 2f, m + 57 * sp, 14 * sp, ink);
        int top = Math.round(m + 73 * sp);
        int bottom = h - softH - m;
        int rowH = Math.round(17 * sp * 1.9f);
        if (items.length > 0) rowH = Math.min(rowH, (bottom - top) / items.length);
        int l = m + gap, r = w - m - gap;
        for (int i = 0; i < items.length; i++) {
            int t = top + i * rowH;
            boolean selected = i == sel;
            if (selected) roundRect(c, l, t, r, t + rowH - 2, 4 * d, accent);
            int itemInk = selected ? (palette == 0 ? 0xFF3C3A32 : bg) : ink;
            float base = t + (rowH - 2) / 2f + 16 * sp * 0.36f;
            text.setTextSize(16 * sp);
            text.setColor(itemInk);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(items[i], l + 6 * d, base, text);
            if (values[i] != null) {
                text.setTextAlign(Paint.Align.RIGHT);
                text.setTextSize(14 * sp);
                c.drawText(values[i], r - 6 * d, base, text);
            }
        }
    }

    private void drawHelp(Canvas c) {
        c.drawColor(bg);
        centered(c, "КАК ИГРАТЬ", w / 2f, m + 23 * sp, 20 * sp, ink);
        String[] lines = {
                "Стрелки или 2 4 6 8 — ход.",
                "Одинаковые плитки сливаются",
                "и дают очки. За один ход",
                "плитка сливается лишь раз.",
                "",
                "OK, 5 или * — отменить.",
                "# — эта подсказка.",
                "Зелёная — новая игра.",
                "",
                "Собери плитку 2048!"
        };
        float lineH = 15 * sp * 1.45f;
        float y = m + 45 * sp;
        for (String line : lines) {
            if (!line.isEmpty()) centered(c, line, w / 2f, y, 15 * sp, ink);
            y += lineH;
        }
    }

    // ---------------- общая отрисовка ----------------

    @Override
    protected void onDraw(Canvas c) {
        if (w == 0 || h == 0) return;
        if (state == MENU) drawMenu(c);
        else if (state == HELP) drawHelp(c);
        else drawGame(c);
        drawSoft(c);
    }

    private void drawSoft(Canvas c) {
        String left = "", middle = "", right = "";
        switch (state) {
            case MENU:
                left = resumable() ? "Игра" : "";
                middle = "Выбор";
                right = "К играм";
                break;
            case PLAY:
                left = "Меню";
                middle = "Отмена";
                right = "Меню";
                break;
            case WIN:
                left = "Меню";
                middle = "Дальше";
                right = "Меню";
                break;
            case OVER:
                left = "Меню";
                middle = "Ещё";
                right = "Меню";
                break;
            case HELP:
                left = "Меню";
                right = "Назад";
                break;
        }
        int sy = h - softH;
        fill.setColor(ThemeColors.withAlpha(ink, 0x50));
        c.drawRect(m, sy, w - m, sy + Math.max(1, d), fill);
        float base = sy + (softH + 15 * sp * 0.7f) / 2f;
        text.setTextSize(15 * sp);
        text.setColor(ink);
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(left, m, base, text);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(middle, w / 2f, base, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(right, w - m, base, text);
    }

    private boolean resumable() {
        return game != null && game.canMove();
    }
}
