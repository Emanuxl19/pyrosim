package io.github.emanuxl19.pyrosim.core;

/**
 * Parâmetros do modelo probabilístico de ignição.
 *
 * @param p0             probabilidade base por passo, a partir de um vizinho ortogonal em chamas
 * @param alpha          expoente da secura do combustível: (1 − M)^alpha
 * @param kWind          sensibilidade ao vento, em s/m
 * @param kSlope         sensibilidade à declividade (adimensional)
 * @param diagonalFactor multiplicador dos vizinhos diagonais, aplicado antes do limite em 1
 */
public record SpreadParameters(float p0, float alpha, float kWind, float kSlope, float diagonalFactor) {

    /**
     * p0, alpha, kWind e kSlope ainda são provisórios. O diagonalFactor 0,3 foi calibrado na tarefa 6: sem vento,
     * deixa a velocidade na diagonal a ±5% da do eixo para p de 0,5 a 1 (1/√2 ≈ 0,707 deixava a frente quadrada).
     */
    public static final SpreadParameters DEFAULT = new SpreadParameters(0.5f, 1f, 0.15f, 3.5f, 0.3f);

    public SpreadParameters {
        if (!(p0 > 0f && p0 <= 1f)) {
            throw new IllegalArgumentException("p0 deve estar em (0, 1]: " + p0);
        }
        if (!(diagonalFactor > 0f && diagonalFactor <= 1f)) {
            throw new IllegalArgumentException("diagonalFactor deve estar em (0, 1]: " + diagonalFactor);
        }
        if (!(alpha >= 0f && kWind >= 0f && kSlope >= 0f)) {
            throw new IllegalArgumentException(
                    "alpha, kWind e kSlope não podem ser negativos: " + alpha + ", " + kWind + ", " + kSlope);
        }
    }
}
