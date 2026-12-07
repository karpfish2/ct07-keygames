package io.github.keygames;

import android.app.Activity;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.WindowManager;

/**
 * Google Dino для кнопочного CT07.
 * OK/5/↑/2 — прыжок, ↓/8 — пригнуться (в воздухе — быстро вниз),
 * зелёная — новая игра, левая софт — меню, правая — пауза → меню → к играм.
 */
public final class DinoActivity extends Activity {
    private static final int M_CONTINUE = 0, M_NEW = 1, M_PALETTE = 2, M_EXIT = 3;
    private static final int TICK_MS = 20;

    private final Handler handler = new Handler();
    private DinoView view;
    private DinoGame game;
    private SharedPreferences prefs;
    private int palette, keySeed, best;
    private boolean newRecord;
    private int[] menuIds = new int[0];
    private long lastTick;

    private final ContentObserver mouseObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            MouseMode.removeSelf(DinoActivity.this);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (view.state != DinoView.PLAY || game == null) return;
            long now = SystemClock.uptimeMillis();
            int dt = (int) Math.max(0, Math.min(50, now - lastTick));
            lastTick = now;
            game.update(dt);
            if (game.over) finishGame();
            else handler.postDelayed(this, TICK_MS);
            view.invalidate();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        MouseMode.removeSelf(this);
        super.onCreate(b);
        prefs = getSharedPreferences("dino", MODE_PRIVATE);
        best = Math.max(0, prefs.getInt("best", 0));
        palette = clamp(prefs.getInt("palette", 0), 0, DinoView.PALETTE_NAMES.length - 1);
        view = new DinoView(this);
        view.setFocusable(false);
        view.best = best;
        setContentView(view);
        openMenu(M_NEW);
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
        pause();
        save();
        getContentResolver().unregisterContentObserver(mouseObserver);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (!has) pause();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void save() {
        if (prefs == null) return;
        prefs.edit().putInt("best", best).putInt("palette", palette).apply();
    }

    private void setState(int state) {
        view.state = state;
        if (state == DinoView.PLAY) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view.invalidate();
    }

    private boolean resumable() {
        return game != null && !game.over;
    }

    private void startTicking(int delay) {
        handler.removeCallbacks(tick);
        lastTick = SystemClock.uptimeMillis() + delay;
        handler.postDelayed(tick, delay);
    }

    private void newGame() {
        game = new DinoGame();
        game.groundY = view.groundY();
        game.start();
        view.game = game;
        view.newRecord = false;
        newRecord = false;
        setState(DinoView.PLAY);
        startTicking(350);
    }

    private void resume() {
        if (!resumable()) return;
        setState(DinoView.PLAY);
        startTicking(250);
    }

    private void pause() {
        if (view == null || view.state != DinoView.PLAY) return;
        handler.removeCallbacks(tick);
        if (game != null) game.setDuck(false);
        setState(DinoView.PAUSE);
    }

    private void finishGame() {
        handler.removeCallbacks(tick);
        newRecord = game.score > best;
        if (newRecord) {
            best = game.score;
            view.best = best;
        }
        view.newRecord = newRecord;
        setState(DinoView.OVER);
        save();
    }

    // ---------------- меню ----------------

    private void openMenu(int focus) {
        handler.removeCallbacks(tick);
        boolean can = resumable();
        int n = 3 + (can ? 1 : 0);
        menuIds = new int[n];
        String[] items = new String[n], values = new String[n];
        int i = 0;
        if (can) menuIds[i++] = M_CONTINUE;
        menuIds[i++] = M_NEW;
        menuIds[i++] = M_PALETTE;
        menuIds[i] = M_EXIT;
        view.sel = 0;
        for (i = 0; i < n; i++) {
            switch (menuIds[i]) {
                case M_CONTINUE: items[i] = "Продолжить"; break;
                case M_NEW: items[i] = "Новая игра"; break;
                case M_PALETTE:
                    items[i] = "Экран";
                    values[i] = "< " + DinoView.PALETTE_NAMES[palette] + " >";
                    break;
                case M_EXIT: items[i] = "К играм"; break;
            }
            if (menuIds[i] == focus) view.sel = i;
        }
        view.items = items;
        view.values = values;
        setState(DinoView.MENU);
    }

    private void select(int id) {
        switch (id) {
            case M_CONTINUE: resume(); break;
            case M_NEW: newGame(); break;
            case M_PALETTE: adjustPalette(1); break;
            case M_EXIT: finish(); break;
        }
    }

    private void adjustPalette(int dir) {
        int n = DinoView.PALETTE_NAMES.length;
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

    private static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_5;
    }

    private boolean playKeyDown(int code, boolean first) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_2:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_5:
                if (first) game.jump();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_8:
                game.setDuck(true);
                return true;
            case KeyEvent.KEYCODE_POUND:
                if (first) pause();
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
            case DinoView.MENU:
                if (menuKeyDown(code, event)) return true;
                break;
            case DinoView.PLAY:
                if (playKeyDown(code, first)) return true;
                break;
            case DinoView.PAUSE:
                if (isOk(code)) {
                    if (first) resume();
                    return true;
                }
                break;
            case DinoView.OVER:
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
                return true;
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyDown(code, event);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_8) {
            if (game != null) game.setDuck(false);
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
                if (event.isCanceled()) return true;
                switch (view.state) {
                    case DinoView.MENU: finish(); break;
                    case DinoView.PLAY: pause(); break;
                    default: openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                switch (view.state) {
                    case DinoView.MENU: resume(); break;
                    default: openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_DPAD_UP:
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
