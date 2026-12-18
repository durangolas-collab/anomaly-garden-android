package com.anomalygarden.game;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.view.WindowManager;

public class MainActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        game = new GameView(this);
        setContentView(game);
    }

    /** Системная кнопка «назад» возвращает в меню, а не закрывает игру. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (game != null && game.goBack()) return;
        super.onBackPressed();
    }
}
