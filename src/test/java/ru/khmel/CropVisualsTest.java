package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

class CropVisualsTest {
    @Test
    void modelNamesFollowLogicalStages() {
        assertEquals("crop_hops_0", CropVisuals.modelName("hops", 0));
        assertEquals("crop_hops_4", CropVisuals.modelName("hops", 4));
        assertEquals("crop_hops_6", CropVisuals.modelName("hops", 6));
        assertEquals("crop_hops_6", CropVisuals.modelName("hops", 99));
        assertEquals("crop_grapes_0", CropVisuals.modelName("grapes", 0));
        assertEquals("crop_grapes_3", CropVisuals.modelName("grapes", 3));
        assertEquals("crop_tobacco_0", CropVisuals.modelName("tobacco_leaf", 0));
        assertEquals("crop_tobacco_4", CropVisuals.modelName("tobacco_leaf", 7));
        assertEquals("crop_tobacco_4", CropVisuals.modelName("tobacco", 7));
        assertEquals("crop_hemp_3", CropVisuals.modelName("hemp", 3));
        assertEquals("crop_mint_4", CropVisuals.modelName("mint", 7));
        assertEquals("crop_wormwood_4", CropVisuals.modelName("wormwood", 7));
        assertEquals("crop_juniper_2", CropVisuals.modelName("juniper", 2));
        assertNotNull(CropVisuals.modelName(null, 0));
    }
}
