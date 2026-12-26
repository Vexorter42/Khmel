package ru.khmel;

/** Итоговый сорт бочки — одна формула для сбора, голограммы и сообщения о статусе. */
public final class BarrelQuality {
    private BarrelQuality() {
    }

    public static Quality predicted(BarrelState st, Drink d, int yearSeconds) {
        if (st.stage == BarrelState.Stage.AGE) {
            Quality ageQ = BarrelManager.agingAccuracy(st.progress, st.required, d.ageYears(), yearSeconds);
            Quality agedQ = Quality.combine(st.inputQuality, Quality.combine(st.quality(), ageQ));
            return agedQ == Quality.POOR ? Quality.NORMAL : agedQ.upgrade();
        }
        return Quality.combine(st.inputQuality, st.quality());
    }
}
