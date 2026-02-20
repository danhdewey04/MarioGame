package com.example.mariogame;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaPlayer;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class GameView extends SurfaceView implements Runnable {
    private Thread gameThread;
    private boolean isPlaying = true;
    private boolean isGameOver = false;
    private Paint paint;
    private SurfaceHolder surfaceHolder;

    // Sprites
    private Bitmap marioBitmap;
    private Bitmap obstacleBitmap;
    private Bitmap coinBitmap;
    private Bitmap backgroundBitmap;

    // Positions
    private int marioX = 100, marioY = 800;
    private int marioVelocityY = 0;
    private int obstacleX, obstacleY;
    private int obstacleSpeed = 12;

    // Coins
    private List<Rect> coins;
    private Random random;

    // Game data
    private int score = 0;
    private int level = 1;
    private SharedPreferences prefs;
    private SharedPreferences.Editor editor;

    // DB
    private GameDatabaseHelper dbHelper;

    // Sounds
    private MediaPlayer victorySound;

    // Jump control
    private boolean hasDoubleJumped = false;
    private boolean doubleJumpAvailable = false;

    // Time tracking
    private long lastSpeedIncreaseTime;

    public GameView(Context context) {
        super(context);

        random = new Random();
        coins = new ArrayList<>();
        surfaceHolder = getHolder();
        paint = new Paint();

        // lấy kích thước màn hình
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;

        // background
        backgroundBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.background);
        backgroundBitmap = Bitmap.createScaledBitmap(
                BitmapFactory.decodeResource(getResources(), R.drawable.background),
                getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels,
                true
        );

        // scale Mario (chiếm khoảng 1/8 chiều rộng màn hình)
        Bitmap rawMario = BitmapFactory.decodeResource(getResources(), R.drawable.mario);
        int marioW = screenW / 8;
        int marioH = rawMario.getHeight() * marioW / rawMario.getWidth();
        marioBitmap = Bitmap.createScaledBitmap(rawMario, marioW, marioH, true);

        // scale obstacle (chiếm khoảng 1/6 chiều rộng màn hình)
        Bitmap rawObs = BitmapFactory.decodeResource(getResources(), R.drawable.obstacle);
        int obsW = screenW / 6;
        int obsH = rawObs.getHeight() * obsW / rawObs.getWidth();
        obstacleBitmap = Bitmap.createScaledBitmap(rawObs, obsW, obsH, true);

        // scale coin (nhỏ hơn Mario)
        Bitmap rawCoin = BitmapFactory.decodeResource(getResources(), R.drawable.coin);
        int coinW = screenW / 12;
        int coinH = rawCoin.getHeight() * coinW / rawCoin.getWidth();
        coinBitmap = Bitmap.createScaledBitmap(rawCoin, coinW, coinH, true);

        prefs = getContext().getSharedPreferences("game_data", Context.MODE_PRIVATE);
        editor = prefs.edit();
        level = prefs.getInt("level", 1);

        dbHelper = new GameDatabaseHelper(getContext());
        victorySound = MediaPlayer.create(getContext(), R.raw.victory);
    }

    @Override
    public void run() {
        while (isPlaying) {
            if (!surfaceHolder.getSurface().isValid()) continue;

            update();
            draw();

            try {
                Thread.sleep(17); // ~60fps
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }
    }

    // Update game state
    private void update() {
        if (isGameOver) return;

        // Gravity
        marioY += marioVelocityY;
        if (marioY < getHeight() - marioBitmap.getHeight() - 50) {
            marioVelocityY += 3;
        } else {
            marioY = getHeight() - marioBitmap.getHeight() - 50;
            marioVelocityY = 0;
        }

        // Obstacle move
        obstacleX -= obstacleSpeed;
        if (obstacleX + obstacleBitmap.getWidth() < 0) {
            obstacleX = getWidth();
            // Spawn coin khi obstacle reset
            if (random.nextInt(100) < 50) {
                int coinX = getWidth() + random.nextInt(500);
                int coinY = getHeight() - marioBitmap.getHeight() - 500;
                coins.add(new Rect(coinX, coinY,
                        coinX + coinBitmap.getWidth(),
                        coinY + coinBitmap.getHeight()));
            }
        }

        // Coins move sang trái cùng obstacle
        List<Rect> collected = new ArrayList<>();
        for (Rect coin : coins) {
            coin.offset(-obstacleSpeed, 0);
            if (Rect.intersects(getRectMario(), coin)) {
                score += 10;
                collected.add(coin);
            }
        }
        coins.removeAll(collected);

        // Check collision obstacle
        if (Rect.intersects(getRectMario(), getRectObstacle())) {
            gameOver();
        }

        // Tăng tốc mỗi 40s
        long now = System.currentTimeMillis();
        if (now - lastSpeedIncreaseTime >= 40000) {
            obstacleSpeed += 2;
            lastSpeedIncreaseTime = now;
        }
    }

    // Draw everything
    private void draw() {
        Canvas canvas = surfaceHolder.lockCanvas();
        if (canvas == null) return;

        canvas.drawColor(Color.CYAN);

        // Background
        canvas.drawBitmap(backgroundBitmap, 0, 0, paint);

        // Mario
        canvas.drawBitmap(marioBitmap, marioX, marioY, paint);

        // Obstacle
        canvas.drawBitmap(obstacleBitmap, obstacleX, obstacleY, paint);

        // Coins
        for (Rect coin : coins) {
            canvas.drawBitmap(coinBitmap, coin.left, coin.top, paint);
        }

        // HUD
        paint.setColor(Color.BLACK);
        paint.setTextSize(60);
        canvas.drawText("Score: " + score, 50, 100, paint);
        canvas.drawText("Level: " + level, 50, 180, paint);

        surfaceHolder.unlockCanvasAndPost(canvas);
    }

    // Game Over logic
    private void gameOver() {
        isGameOver = true;
        isPlaying = false;
        dbHelper.saveResult(score, level);

        // phát nhạc
        if (victorySound != null) {
            victorySound.start();
        }

        post(() -> new AlertDialog.Builder(getContext())

                .setTitle("Game Over")
                .setMessage("Bạn đã thua! Điểm: " + score)
                .setCancelable(false)
                .setPositiveButton("Try Again", (dialog, which) -> {
                    Context ctx = getContext();
                    ctx.startActivity(new Intent(ctx, GameActivity.class));
                })
                .setNegativeButton("Thoát", (dialog, which) -> {
                    Context ctx = getContext();
                    ctx.startActivity(new Intent(ctx, MainActivity.class));
                })
                .show());
    }

    public void pause() {
        isPlaying = false;
        try {
            if (gameThread != null) gameThread.join();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    public void resume() {
        isPlaying = true;
        isGameOver = false;
        gameThread = new Thread(this);
        gameThread.start();
    }

    private Rect getRectMario() {
        return new Rect(marioX, marioY,
                marioX + marioBitmap.getWidth(),
                marioY + marioBitmap.getHeight());
    }

    private Rect getRectObstacle() {
        return new Rect(obstacleX, obstacleY,
                obstacleX + obstacleBitmap.getWidth(),
                obstacleY + obstacleBitmap.getHeight());
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (isGameOver) return false;

        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            if (marioVelocityY == 0) {
                marioVelocityY = -60; // nhảy cao
                hasDoubleJumped = false;
            } else if (doubleJumpAvailable && !hasDoubleJumped) {
                marioVelocityY = -80;
                hasDoubleJumped = true;
            }
            return true;
        }
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        marioY = h - marioBitmap.getHeight() - 50;
        obstacleX = w;
        obstacleY = h - obstacleBitmap.getHeight() - 50;
    }
}
