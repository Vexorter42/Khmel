package ru.khmel;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;

/** Состояние котла: набор ингредиентов, варка сусла или перегонка браги. */
public final class CauldronState {
    public enum Mode {BOIL, DISTILL}

    public Location loc;
    public Mode mode;
    public String drinkId;
    public List<String> added = new ArrayList<>();
    /** Кол-во бутылок браги, поставленных на перегонку (для DISTILL). */
    public int batches;
    public Quality inputQuality = Quality.NORMAL;
    /** 0 — ингредиенты ещё собираются; >0 — идёт процесс. */
    public double required;
    public double progress;
    public int outputPortions;

    public boolean collecting() {
        return required <= 0.0;
    }

    public boolean ready() {
        return required > 0.0 && progress >= required;
    }
}
