package ru.khmel;

import org.bukkit.Location;

/** Состояние одной собранной бочки (мультиблока). */
public final class BarrelState {
    public enum Stage {FERMENT, AGE}

    public Location hatch;
    public String drinkId;
    public Stage stage;
    public int portions;
    public boolean started;
    public double progress;
    public double required;
    public double envTime;
    public double envScore;
    public double heatExposure;
    public boolean spoiled;
    public Quality inputQuality = Quality.NORMAL;

    public boolean done() {
        return started && progress >= required;
    }

    public Quality quality() {
        double avg = envTime > 0 ? envScore / envTime : 0.5;
        return Quality.fromScore(avg);
    }

    public double avgFit() {
        return envTime > 0 ? envScore / envTime : 0.5;
    }
}
