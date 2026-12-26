package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BarrelQualityTest {
    private static BarrelState aged(Quality input, double envScore, double extraProgress) {
        Drink d = new Drinks().get("absinthe");
        BarrelState st = new BarrelState();
        st.stage = BarrelState.Stage.AGE;
        st.inputQuality = input;
        st.envTime = 1;
        st.envScore = envScore;
        st.required = 1200.0 * 2;
        st.progress = st.required + extraProgress;
        return st;
    }

    @Test
    void usesSameFormulaAsCollect() {
        Drink d = new Drinks().get("absinthe");
        int year = 1200;
        // сырьё отличное, условия отличные, точно в срок -> отличное
        assertEquals(Quality.EXCELLENT, BarrelQuality.predicted(aged(Quality.EXCELLENT, 1.0, 0), d, year));
        // всё плохое -> не ниже обычного (как при сборе)
        assertEquals(Quality.NORMAL, BarrelQuality.predicted(aged(Quality.POOR, 0.0, 0), d, year));
        // просрочка на весь допуск -> точность низкая, итог не «отличное»
        BarrelState late = aged(Quality.NORMAL, 0.6, year);
        Quality predicted = BarrelQuality.predicted(late, d, year);
        assertEquals(Quality.NORMAL, predicted);
    }
}
