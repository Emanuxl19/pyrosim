package io.github.emanuxl19.pyrosim.core;

/**
 * Regra de ignição do autômato celular: funções puras, sem estado, para o motor da CPU e o kernel da GPU.
 * <p>
 * Convenções em {@code docs/fase-1.md}.
 */
public final class SpreadRule {

    private static final float RAIZ_DE_2 = (float) Math.sqrt(2);

    private SpreadRule() {
    }

    /**
     * Probabilidade de ignição a partir de um único vizinho em chamas:
     * {@code clamp(f_d · p0 · F · (1 − M)^alpha · e^(kWind · windAlong) · e^(kSlope · slope), 0, 1)},
     * com {@code f_d = diagonalFactor} se o vizinho for diagonal e 1 caso contrário.
     *
     * @param fuel      combustível da célula candidata, de 0 a 1
     * @param moisture  umidade da célula candidata, de 0 a 1
     * @param windAlong componente do vento na direção vizinho → candidata (W · d̂), em m/s
     * @param slope     declividade vizinho → candidata, positiva morro acima
     * @param diagonal  se o vizinho está na diagonal
     */
    public static float neighborProbability(float fuel, float moisture, float windAlong, float slope,
                                            boolean diagonal, SpreadParameters params) {
        float fd = diagonal ? params.diagonalFactor() : 1f;
        double secura = Math.pow(1.0 - moisture, params.alpha());
        double p = fd * params.p0() * fuel * secura
                * Math.exp(params.kWind() * windAlong)
                * Math.exp(params.kSlope() * slope);
        return (float) Math.min(1.0, Math.max(0.0, p));
    }

    /**
     * Probabilidade de a célula (x, y) entrar em combustão neste passo, combinando os vizinhos em chamas
     * como tentativas independentes: {@code P = 1 − Π(1 − p_j)}. Vale 0 se a célula não estiver
     * {@link CellState#UNBURNED}. Não altera {@code state}.
     */
    public static float ignitionProbability(int x, int y, byte[] state, Landscape landscape,
                                            Weather weather, SpreadParameters params) {
        int i = landscape.index(x, y);
        if (state[i] != CellState.UNBURNED) {
            return 0f;
        }

        float[] elevation = landscape.elevation();
        float[] fuel = landscape.fuel();
        float[] moisture = landscape.moisture();
        // a umidade do ar no dia molha ou seca o combustível de todas as células
        float umidade = Math.min(1f, moisture[i] * weather.moistureFactor());
        float sobrevivencia = 1f;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0) {
                    continue;
                }
                int nx = x + dx;
                int ny = y + dy;
                if (nx < 0 || ny < 0 || nx >= landscape.width() || ny >= landscape.height()) {
                    continue;
                }
                int n = landscape.index(nx, ny);
                if (state[n] != CellState.BURNING) {
                    continue;
                }

                boolean diagonal = dx != 0 && dy != 0;
                float distancia = diagonal ? RAIZ_DE_2 : 1f;
                // d̂ aponta do vizinho para a candidata: (−dx, −dy) / distância
                float windAlong = -(weather.windX() * dx + weather.windY() * dy) / distancia;
                float slope = (elevation[i] - elevation[n]) / (landscape.cellSizeMeters() * distancia);
                float p = neighborProbability(fuel[i], umidade, windAlong, slope, diagonal, params);
                sobrevivencia *= 1f - p;
            }
        }
        return 1f - sobrevivencia;
    }
}
