package net.villagercivilization;

import net.villagercivilization.village.VillageTerrain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** O chão que serve para a aldeia grande e para a muralha. */
class VillageTerrainTest {

    /** Um chão que sobe {@code rise} blocos de uma ponta à outra. */
    private static int[] ground(int count, int base, int rise) {
        int[] heights = new int[count];
        for (int n = 0; n < count; n++) {
            heights[n] = base + (n * rise) / count;
        }
        return heights;
    }

    @Test
    void gentleGroundIsFlat() {
        assertTrue(VillageTerrain.flat(ground(81, 64, 0), 0), "chão liso");
        assertTrue(VillageTerrain.flat(ground(81, 64, VillageTerrain.MAX_SLOPE), 0), "uma ladeira suave");
    }

    @Test
    void aLonePeakDoesNotCondemnThePlace() {
        int[] heights = ground(81, 64, 4);
        heights[10] = 120;
        heights[20] = 30;
        assertTrue(VillageTerrain.flat(heights, 0), "um pico e um buraco isolados");
    }

    @Test
    void hillsAndWaterAreRough() {
        assertFalse(VillageTerrain.flat(ground(81, 64, 40), 0), "um morro");
        assertFalse(VillageTerrain.flat(ground(81, 64, 0), 20), "um quarto debaixo d'água");
        assertTrue(VillageTerrain.flat(ground(81, 64, 0), 8), "um riacho no canto");
    }
}
