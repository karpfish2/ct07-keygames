package io.github.keygames;

import java.util.Random;

/** Логика Flappy Bird без Android: гравитация, взмах, трубы и очки за пролёт. */
final class FlappyGame {
    static final int WIDTH = 240, MAX_PIPES = 6;
    static final int BIRD_X = 52, PIPE_W = 34, GAP = 86, SPACING = 138;

    final Random rnd;
    int groundY = 274;
    float birdY, vy, time, speed;
    int score;
    boolean over, started;

    /** Координата левого края трубы и верхний край проёма. */
    final float[] px = new float[MAX_PIPES], gapY = new float[MAX_PIPES];
    final boolean[] scored = new boolean[MAX_PIPES];
    int count;

    FlappyGame() {
        this(new Random());
    }

    FlappyGame(Random rnd) {
        this.rnd = rnd;
    }

    void start() {
        birdY = groundY * 0.45f;
        vy = 0;
        time = 0;
        speed = 78;
        score = 0;
        over = false;
        started = false;
        count = 0;
    }

    void flap() {
        if (over) return;
        started = true;
        vy = -285;
    }

    void update(int dtMs) {
        if (over) return;
        float dt = Math.min(50, Math.max(0, dtMs)) / 1000f;
        time += dt;
        if (!started) {
            birdY = groundY * 0.45f + (float) Math.sin(time * 4) * 4;
            return;
        }

        vy += 950 * dt;
        birdY += vy * dt;
        if (birdY < 10) {
            birdY = 10;
            vy = Math.max(0, vy);
        }
        speed = 78 + Math.min(30, score * 1.2f);

        if (count == 0) addPipe(WIDTH + 30);
        for (int i = 0; i < count; i++) {
            px[i] -= speed * dt;
            if (!scored[i] && px[i] + PIPE_W < BIRD_X - 9) {
                scored[i] = true;
                score++;
            }
            if (hitsPipe(i)) {
                over = true;
                return;
            }
        }
        if (px[0] + PIPE_W < 0) {
            for (int i = 1; i < count; i++) {
                px[i - 1] = px[i];
                gapY[i - 1] = gapY[i];
                scored[i - 1] = scored[i];
            }
            count--;
        }
        if (count > 0 && px[count - 1] < WIDTH - SPACING && count < MAX_PIPES) {
            addPipe(px[count - 1] + SPACING);
        }
        if (birdY + 8 >= groundY) {
            birdY = groundY - 8;
            over = true;
        }
    }

    private void addPipe(float x) {
        int i = count++;
        px[i] = x;
        int min = 48;
        int max = Math.max(min + 1, groundY - GAP - 58);
        gapY[i] = min + rnd.nextInt(max - min);
        scored[i] = false;
    }

    private boolean hitsPipe(int i) {
        float bl = BIRD_X - 8, br = BIRD_X + 8;
        float bt = birdY - 7, bb = birdY + 7;
        if (br < px[i] || bl > px[i] + PIPE_W) return false;
        return bt < gapY[i] || bb > gapY[i] + GAP;
    }
}
