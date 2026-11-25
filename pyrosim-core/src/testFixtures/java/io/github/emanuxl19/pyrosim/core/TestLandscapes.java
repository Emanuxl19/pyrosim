package io.github.emanuxl19.pyrosim.core;

/** Terrenos prontos para testes que comparam motores. */
public final class TestLandscapes {

    private TestLandscapes() {
    }

    /** Morros, combustível e umidade variando por célula e um lago no meio, para exercitar todos os caminhos. */
    public static Landscape varied(int side) {
        var landscape = Landscape.flat(side, side, 10f, 1f, 0f);
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int i = y * side + x;
                landscape.setElevation(x, y, (float) (30 * Math.sin(x / 11.0) + 25 * Math.cos(y / 17.0)));
                landscape.setFuel(x, y, 0.5f + 0.5f * CounterRng.uniform(1L, 0, i));
                landscape.setMoisture(x, y, 0.3f * CounterRng.uniform(2L, 0, i));
                int dx = x - side / 2 - side / 8;
                int dy = y - side / 2;
                if (dx * dx + dy * dy < (side / 12) * (side / 12)) {
                    landscape.setBarrier(x, y);
                }
            }
        }
        return landscape;
    }
}
