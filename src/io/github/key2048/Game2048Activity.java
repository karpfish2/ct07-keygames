package io.github.key2048;

import android.app.Activity;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;

/**
 * 2048 для кнопочного CT07: стрелки или 2/4/6/8 — ход, OK/5/* — отмена,
 * зелёная — новая игра, левая софт — меню, правая — меню/назад.
 * Позиция, рекорд и десять отмен сохраняются после каждого хода.
 */
public final class Game2048Activity extends Activity {
    private static final int M_CONTINUE = 0, M_NEW = 1, M_UNDO = 2;
    private static final int M_PALETTE = 3, M_HELP = 4, M_EXIT = 5;
    private static final int FRAME_MS = 16, ANIMATION_MS = 140;

    private final Handler handler = new Handler();
    private Game2048View view;
    private Game game;
    private SharedPreferences prefs;
    private int palette, keySeed, best;
    private boolean goalShown, newRecord, animating;
    private int[] menuIds = new int[0];

    private final ContentObserver mouseObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            MouseMode.removeSelf(Game2048Activity.this);
        }
    };

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!animating) return;
            if (SystemClock.uptimeMillis() - view.animationStart >= ANIMATION_MS) {
                finishAnimation(true);
            } else {
                view.invalidate();
                handler.postDelayed(this, FRAME_MS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        MouseMode.removeSelf(this);
        super.onCreate(b);
        prefs = getSharedPreferences("game2048", MODE_PRIVATE);
        best = Math.max(0, prefs.getInt("best", 0));
        palette = clamp(prefs.getInt("palette", 0), 0, Game2048View.PALETTE_NAMES.length - 1);
        goalShown = prefs.getBoolean("goalShown", false);
        game = Game.load(prefs.getString("game", null));

        view = new Game2048View(this);
        view.setFocusable(false); // клавиши обрабатывает активити, а не системный поиск фокуса
        view.game = game;
        view.best = best;
        setContentView(view);

        if (game == null) newGame();
        else if (game.won && !goalShown) setState(Game2048View.WIN);
        else if (!game.canMove()) setState(Game2048View.OVER);
        else setState(Game2048View.PLAY);
    }

    @Override
    protected void onResume() {
        super.onResume();
        MouseMode.removeSelf(this);
        getContentResolver().registerContentObserver(MouseMode.URI, false, mouseObserver);
        keySeed = ThemeColors.defaultSeed(this, 4);
        view.setPalette(palette, keySeed);
    }

    @Override
    protected void onPause() {
        finishAnimation(false);
        save();
        getContentResolver().unregisterContentObserver(mouseObserver);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void save() {
        if (prefs == null) return;
        prefs.edit()
                .putInt("best", best)
                .putInt("palette", palette)
                .putBoolean("goalShown", goalShown)
                .putString("game", game != null ? game.save() : null)
                .apply();
    }

    private void setState(int state) {
        view.state = state;
        view.invalidate();
    }

    private boolean resumable() {
        return game != null && game.canMove();
    }

    private void newGame() {
        finishAnimation(false);
        game = new Game();
        game.start();
        view.game = game;
        goalShown = false;
        newRecord = false;
        view.newRecord = false;
        setState(Game2048View.PLAY);
        save();
    }

    private void resume() {
        if (!resumable()) return;
        if (game.won && !goalShown) setState(Game2048View.WIN);
        else setState(Game2048View.PLAY);
    }

    private void updateRecord() {
        if (game.score > best) {
            best = game.score;
            view.best = best;
            newRecord = true;
            view.newRecord = true;
        }
    }

    private void move(int dir) {
        if (view.state != Game2048View.PLAY) return;
        if (animating) finishAnimation(true);
        if (view.state != Game2048View.PLAY) return;
        if (!game.move(dir)) {
            if (!game.canMove()) setState(Game2048View.OVER);
            return;
        }
        updateRecord();
        save();
        animating = true;
        view.animating = true;
        view.animationStart = SystemClock.uptimeMillis();
        setState(Game2048View.PLAY);
        handler.removeCallbacks(frame);
        handler.postDelayed(frame, FRAME_MS);
    }

    private void finishAnimation(boolean showOutcome) {
        handler.removeCallbacks(frame);
        animating = false;
        if (view != null) {
            view.animating = false;
            view.invalidate();
        }
        if (!showOutcome || game == null || view.state != Game2048View.PLAY) return;
        if (game.won && !goalShown) {
            goalShown = true;
            setState(Game2048View.WIN);
            save();
        } else if (!game.canMove()) {
            setState(Game2048View.OVER);
        }
    }

    private void undo() {
        if (game == null || !game.canUndo()) return;
        finishAnimation(false);
        if (game.undo()) {
            setState(Game2048View.PLAY);
            save();
        }
    }

    // ---------------- меню ----------------

    private void openMenu(int focus) {
        finishAnimation(false);
        boolean canContinue = resumable();
        boolean canUndo = game != null && game.canUndo();
        int n = 4 + (canContinue ? 1 : 0) + (canUndo ? 1 : 0);
        menuIds = new int[n];
        String[] items = new String[n], values = new String[n];
        int i = 0;
        if (canContinue) menuIds[i++] = M_CONTINUE;
        menuIds[i++] = M_NEW;
        if (canUndo) menuIds[i++] = M_UNDO;
        menuIds[i++] = M_PALETTE;
        menuIds[i++] = M_HELP;
        menuIds[i] = M_EXIT;
        view.sel = 0;
        for (i = 0; i < n; i++) {
            switch (menuIds[i]) {
                case M_CONTINUE: items[i] = "Продолжить"; break;
                case M_NEW: items[i] = "Новая игра"; break;
                case M_UNDO: items[i] = "Отменить ход"; break;
                case M_PALETTE:
                    items[i] = "Экран";
                    values[i] = "< " + Game2048View.PALETTE_NAMES[palette] + " >";
                    break;
                case M_HELP: items[i] = "Как играть"; break;
                case M_EXIT: items[i] = "К играм"; break;
            }
            if (menuIds[i] == focus) view.sel = i;
        }
        view.items = items;
        view.values = values;
        setState(Game2048View.MENU);
    }

    private void select(int id) {
        switch (id) {
            case M_CONTINUE: resume(); break;
            case M_NEW: newGame(); break;
            case M_UNDO: undo(); break;
            case M_PALETTE: adjustPalette(1); break;
            case M_HELP: setState(Game2048View.HELP); break;
            case M_EXIT: finish(); break;
        }
    }

    private void adjustPalette(int dir) {
        int n = Game2048View.PALETTE_NAMES.length;
        palette = (palette + dir + n) % n;
        view.setPalette(palette, keySeed);
        save();
        openMenu(M_PALETTE);
    }

    private boolean menuKeyDown(int code, KeyEvent event) {
        int n = menuIds.length;
        boolean first = event.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                view.sel = (view.sel - 1 + n) % n;
                view.invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                view.sel = (view.sel + 1) % n;
                view.invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (menuIds[view.sel] == M_PALETTE) adjustPalette(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (menuIds[view.sel] == M_PALETTE) adjustPalette(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (first) select(menuIds[view.sel]);
                return true;
        }
        if (code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9) {
            int i = code - KeyEvent.KEYCODE_1;
            if (first && i < n) {
                view.sel = i;
                select(menuIds[i]);
            }
            return true;
        }
        return false;
    }

    // ---------------- клавиши ----------------

    private static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_5;
    }

    private boolean playKeyDown(int code, boolean first) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_4:
                move(Game.LEFT);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_6:
                move(Game.RIGHT);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_2:
                move(Game.UP);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_8:
                move(Game.DOWN);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_5:
            case KeyEvent.KEYCODE_STAR:
                if (first) undo();
                return true;
            case KeyEvent.KEYCODE_POUND:
                if (first) setState(Game2048View.HELP);
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        boolean first = event.getRepeatCount() == 0;
        if (code == KeyEvent.KEYCODE_CALL) {
            if (first) newGame();
            return true;
        }
        switch (view.state) {
            case Game2048View.MENU:
                if (menuKeyDown(code, event)) return true;
                break;
            case Game2048View.PLAY:
                if (playKeyDown(code, first)) return true;
                break;
            case Game2048View.WIN:
                if (isOk(code)) {
                    if (first) {
                        goalShown = true;
                        setState(Game2048View.PLAY);
                        save();
                    }
                    return true;
                }
                break;
            case Game2048View.OVER:
                if (isOk(code)) {
                    if (first) newGame();
                    return true;
                }
                break;
        }
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                return true; // BACK и MENU действуют на отпускании
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyDown(code, event);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent event) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
                if (event.isCanceled()) return true;
                switch (view.state) {
                    case Game2048View.MENU: finish(); break;
                    case Game2048View.HELP: openMenu(M_HELP); break;
                    default: openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                switch (view.state) {
                    case Game2048View.MENU: resume(); break;
                    case Game2048View.HELP: openMenu(M_HELP); break;
                    default: openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                return true;
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyUp(code, event);
    }
}
