package io.github.keygames;

import java.util.Random;

/**
 * Логика раннера Google Dino без Android: динозаврик бежит сам, игрок прыгает и пригибается.
 * Координаты — пиксели экрана 240×320; землю задаёт View через {@link #groundY}.
 */
final class DinoGame {
    static final int WIDTH = 240, MAX_OBS = 8;
    private static final float GRAVITY = 1250, JUMP = -430;

    final Random rnd;
    int groundY = 257;
    float playerY = groundY, vy, distance, speed = 150, spawnIn;
    int score;
    boolean over, onGround = true, duck;

    /** Тип: 0 — кактус, 1 — группа кактусов, 2 — птица. Координаты — верх препятствия. */
    final int[] type = new int[MAX_OBS], ow = new int[MAX_OBS], oh = new int[MAX_OBS];
    final float[] ox = new float[MAX_OBS], oy = new float[MAX_OBS];
    int count;

    DinoGame() {
        this(new Random());
    }

    DinoGame(Random rnd) {
        this.rnd = rnd;
    }

    void start() {
        playerY = groundY;
        vy = 0;
        distance = 0;
        speed = 150;
        spawnIn = 300;
        score = 0;
        over = false;
        onGround = true;
        duck = false;
        count = 0;
    }

    void jump() {
        if (over || !onGround || duck) return;
        vy = JUMP;
        onGround = false;
    }

    void setDuck(boolean value) {
        duck = value && !over;
    }

    int playerWidth() {
        return duck && onGround ? 48 : 44;
    }

    int playerHeight() {
        return duck && onGround ? 24 : 40;
    }

    void update(int dtMs) {
        if (over) return;
        float dt = Math.min(50, Math.max(0, dtMs)) / 1000f;
        speed = Math.min(280, 150 + score * 0.9f);
        distance += speed * dt;
        score = (int) (distance / 22);

        if (!onGround) {
            vy += GRAVITY * dt;
            if (duck) vy += 1600 * dt; // в воздухе вниз — быстрое приземление
            playerY += vy * dt;
            if (playerY >= groundY) {
                playerY = groundY;
                vy = 0;
                onGround = true;
            }
        }

        spawnIn -= speed * dt;
        if (spawnIn <= 0 && count < MAX_OBS) spawn();
        for (int i = 0; i < count; i++) {
            ox[i] -= speed * dt;
            if (ox[i] + ow[i] < 0) {
                int last = --count;
                type[i] = type[last];
                ow[i] = ow[last];
                oh[i] = oh[last];
                ox[i] = ox[last];
                oy[i] = oy[last];
                i--;
                continue;
            }
            if (hits(i)) {
                over = true;
                duck = false;
                return;
            }
        }
    }

    private void spawn() {
        int roll = rnd.nextInt(100);
        int kind = score < 80 || roll < 55 ? 0 : roll < 80 ? 1 : 2;
        int i = count++;
        type[i] = kind;
        ox[i] = WIDTH + 12;
        if (kind == 0) {
            ow[i] = 14;
            oh[i] = 28 + rnd.nextInt(3) * 6;
            oy[i] = groundY - oh[i];
        } else if (kind == 1) {
            ow[i] = 30;
            oh[i] = 34;
            oy[i] = groundY - oh[i];
        } else {
            ow[i] = 30;
            oh[i] = 20;
            oy[i] = groundY - (rnd.nextBoolean() ? 42 : 72);
        }
        spawnIn = 135 + rnd.nextInt(125) + speed * 0.18f;
    }

    private boolean hits(int i) {
        float pl = 30 + 6, pr = 30 + playerWidth() - 6;
        float pt = playerY - playerHeight() + 4, pb = playerY - 2;
        float ol = ox[i] + 2, or = ox[i] + ow[i] - 2;
        float ot = oy[i] + 2, ob = oy[i] + oh[i] - 1;
        return pl < or && pr > ol && pt < ob && pb > ot;
    }
}
