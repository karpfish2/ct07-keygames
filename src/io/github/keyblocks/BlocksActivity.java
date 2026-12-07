package io.github.keyblocks;

import android.app.Activity;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.WindowManager;

/**
 * «Падающие блоки» для кнопочного CT07.
 *   ←/→ или 4/6 — сдвиг (удержание — автоповтор), ↓ или 8 — ускорить падение,
 *   OK, 5 или 3 — поворот по часовой, 1 — против, ↑ или 2 — сбросить вниз, * — запас, # — пауза,
 *   зелёная — новая игра, левая софт — меню, правая софт — пауза → меню → выход.
 * Игра сохраняется при сворачивании и после убийства процесса продолжается с паузы.
 */
public final class BlocksActivity extends Activity {
    private static final int M_CONTINUE = 0, M_NEW = 1, M_LEVEL = 2, M_GHOST = 3, M_PALETTE = 4, M_RECORDS = 5, M_EXIT = 6;
    private static final int TICK_MS = 20, START_DELAY = 300, FILL_MS = 35;

    private BlocksView view;
    private Game game;
    private SharedPreferences prefs;
    private int palette, keySeed;
    private long lastTick;
    private int[] menuIds = new int[0];
    private final Handler handler = new Handler();

    private final ContentObserver mouseObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            MouseMode.removeSelf(BlocksActivity.this);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (view.state != BlocksView.PLAY || game == null) return;
            long now = SystemClock.uptimeMillis();
            int dt = (int) Math.max(0, Math.min(100, now - lastTick));
            lastTick = now;
            if (game.update(dt)) view.invalidate();
            if (game.over) startDying();
            else handler.postDelayed(this, TICK_MS);
        }
    };

    /** Проигрыш: стакан заполняется снизу вверх, потом окно «Конец игры». */
    private final Runnable fill = new Runnable() {
        @Override
        public void run() {
            if (view.state != BlocksView.DYING) return;
            view.overFill++;
            view.invalidate();
            if (view.overFill < Game.ROWS) handler.postDelayed(this, FILL_MS);
            else finishGame();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        MouseMode.removeSelf(this);
        super.onCreate(b);
        prefs = getSharedPreferences("blocks", MODE_PRIVATE);
        view = new BlocksView(this);
        view.setFocusable(false); // все клавиши приходят в onKeyDown активити
        setContentView(view);

        view.level = clamp(prefs.getInt("level", 1), 1, 9);
        view.ghost = prefs.getBoolean("ghost", true);
        palette = clamp(prefs.getInt("palette", 0), 0, BlocksView.PALETTE_NAMES.length - 1);
        for (int lv = 1; lv <= 9; lv++) view.best[lv] = prefs.getInt("best" + lv, 0);
        game = Game.load(prefs.getString("game", null));
        view.game = game;
        if (game != null) setState(BlocksView.PAUSE);
        else openMenu(M_NEW);
    }

    @Override
    protected void onResume() {
        super.onResume();
        MouseMode.removeSelf(this);
        getContentResolver().registerContentObserver(MouseMode.URI, false, mouseObserver);
        keySeed = ThemeColors.defaultSeed(this, 3);
        view.setPalette(palette, keySeed);
        if (view.state == BlocksView.DYING) finishGame();
    }

    @Override
    protected void onPause() {
        super.onPause();
        getContentResolver().unregisterContentObserver(mouseObserver);
        handler.removeCallbacks(tick);
        handler.removeCallbacks(fill);
        pause();
        save();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        view.release();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (!has) pause(); // шторка, входящий звонок, системный диалог
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) view.release(); // подложка пересоздастся при показе
    }

    private void save() {
        SharedPreferences.Editor e = prefs.edit()
                .putInt("level", view.level)
                .putBoolean("ghost", view.ghost)
                .putInt("palette", palette)
                .putString("game", game != null && !game.over ? game.save() : null);
        for (int lv = 1; lv <= 9; lv++) e.putInt("best" + lv, view.best[lv]);
        e.apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------------- состояния ----------------

    private void setState(int s) {
        view.state = s;
        if (s == BlocksView.PLAY) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
        handler.removeCallbacks(fill);
        game = new Game(view.level);
        game.start();
        view.game = game;
        view.newRecord = false;
        view.overFill = 0;
        setState(BlocksView.PLAY);
        save(); // чтобы после внезапной смерти процесса не воскресла прошлая игра
        startTicking(START_DELAY);
    }

    private void resume() {
        if (!resumable()) return;
        setState(BlocksView.PLAY);
        startTicking(START_DELAY);
    }

    private void pause() {
        if (view.state != BlocksView.PLAY) return;
        handler.removeCallbacks(tick);
        game.releaseAll();
        setState(BlocksView.PAUSE);
        save(); // force-stop или выдернутая батарея не дают onPause
    }

    private void startDying() {
        handler.removeCallbacks(tick);
        view.overFill = 0;
        setState(BlocksView.DYING);
        handler.postDelayed(fill, FILL_MS);
    }

    private void finishGame() {
        handler.removeCallbacks(fill);
        view.overFill = Game.ROWS;
        int lv = game.startLevel;
        view.newRecord = game.score > view.best[lv];
        if (view.newRecord) view.best[lv] = game.score;
        setState(BlocksView.OVER);
        save();
    }

    // ---------------- меню ----------------

    private void openMenu(int focus) {
        handler.removeCallbacks(tick);
        boolean can = resumable();
        int n = can ? 7 : 6;
        menuIds = new int[n];
        String[] items = new String[n], values = new String[n];
        int i = 0;
        if (can) menuIds[i++] = M_CONTINUE;
        menuIds[i++] = M_NEW;
        menuIds[i++] = M_LEVEL;
        menuIds[i++] = M_GHOST;
        menuIds[i++] = M_PALETTE;
        menuIds[i++] = M_RECORDS;
        menuIds[i] = M_EXIT;
        view.sel = 0;
        for (i = 0; i < n; i++) {
            switch (menuIds[i]) {
                case M_CONTINUE: items[i] = "Продолжить"; break;
                case M_NEW: items[i] = "Новая игра"; break;
                case M_LEVEL: items[i] = "Уровень"; values[i] = "< " + view.level + " >"; break;
                case M_GHOST: items[i] = "Тень"; values[i] = view.ghost ? "< вкл >" : "< выкл >"; break;
                case M_PALETTE: items[i] = "Экран"; values[i] = "< " + BlocksView.PALETTE_NAMES[palette] + " >"; break;
                case M_RECORDS: items[i] = "Рекорды"; break;
                case M_EXIT: items[i] = "К играм"; break;
            }
            if (menuIds[i] == focus) view.sel = i;
        }
        view.items = items;
        view.values = values;
        setState(BlocksView.MENU);
    }

    private void select(int id) {
        switch (id) {
            case M_CONTINUE: resume(); break;
            case M_NEW: newGame(); break;
            case M_LEVEL:
            case M_GHOST:
            case M_PALETTE: adjust(id, 1); break;
            case M_RECORDS: setState(BlocksView.RECORDS); break;
            case M_EXIT: finish(); break;
        }
    }

    private void adjust(int id, int dir) {
        if (id == M_LEVEL) {
            view.level = (view.level - 1 + dir + 9) % 9 + 1;
        } else if (id == M_GHOST) {
            view.ghost = !view.ghost;
        } else if (id == M_PALETTE) {
            int n = BlocksView.PALETTE_NAMES.length;
            palette = (palette + dir + n) % n;
            view.setPalette(palette, keySeed);
        } else {
            return;
        }
        save();
        openMenu(id);
    }

    private boolean menuKeyDown(int code, KeyEvent e) {
        int n = menuIds.length;
        boolean first = e.getRepeatCount() == 0;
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
                adjust(menuIds[view.sel], -1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                adjust(menuIds[view.sel], 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (first) select(menuIds[view.sel]);
                return true;
        }
        if (code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9) { // цифра = номер пункта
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
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_5;
    }

    /** Клавиши в игре. @return обработана ли. */
    private boolean playKeyDown(int code, boolean first) {
        boolean dirty = false;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_4:
                if (first) dirty = game.pressShift(Game.LEFT); // повторы делает Game сам
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_6:
                if (first) dirty = game.pressShift(Game.RIGHT);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_8:
                if (first) dirty = game.pressSoft();
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_5:
            case KeyEvent.KEYCODE_3:
                if (first) dirty = game.rotate(1);
                break;
            case KeyEvent.KEYCODE_1:
                if (first) dirty = game.rotate(-1);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_2:
                if (first) dirty = game.hardDrop();
                break;
            case KeyEvent.KEYCODE_STAR:
                if (first) dirty = game.holdPiece();
                break;
            case KeyEvent.KEYCODE_POUND:
                if (first) pause();
                return true;
            default:
                return false;
        }
        if (game.over) startDying();
        else if (dirty) view.invalidate();
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        boolean first = e.getRepeatCount() == 0;
        if (code == KeyEvent.KEYCODE_CALL) {
            if (first && view.state != BlocksView.DYING) newGame();
            return true;
        }
        switch (view.state) {
            case BlocksView.MENU:
                if (menuKeyDown(code, e)) return true;
                break;
            case BlocksView.PLAY:
                if (playKeyDown(code, first)) return true;
                break;
            case BlocksView.PAUSE:
                if (isOk(code) || code == KeyEvent.KEYCODE_POUND) {
                    if (first) resume();
                    return true;
                }
                break;
            case BlocksView.OVER:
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
                return true; // действие (если есть) — на onKeyUp
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_4:
                if (game != null) game.releaseShift(Game.LEFT);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_6:
                if (game != null) game.releaseShift(Game.RIGHT);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_8:
                if (game != null) game.releaseSoft();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
                if (e.isCanceled()) return true;
                switch (view.state) {
                    case BlocksView.MENU: finish(); break;
                    case BlocksView.RECORDS: openMenu(M_RECORDS); break;
                    case BlocksView.PLAY: pause(); break;
                    case BlocksView.PAUSE:
                    case BlocksView.OVER: openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                switch (view.state) {
                    case BlocksView.MENU: if (resumable()) setState(BlocksView.PAUSE); break;
                    case BlocksView.RECORDS: openMenu(M_RECORDS); break;
                    case BlocksView.PLAY:
                    case BlocksView.PAUSE:
                    case BlocksView.OVER: pause(); openMenu(M_CONTINUE); break;
                }
                return true;
            case KeyEvent.KEYCODE_CALL:
                return true; // иначе PhoneWindow откроет звонилку
        }
        return super.onKeyUp(code, e);
    }
}
