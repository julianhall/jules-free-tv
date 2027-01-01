package com.julesfreetv.player;

import android.app.Application;

public class App extends Application {
    public static Repo repo;
    @Override public void onCreate() { super.onCreate(); repo = new Repo(this); }
}
