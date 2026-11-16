package io.github.emanuxl19.pyrosim.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpreadParametersTest {

    @ParameterizedTest
    @ValueSource(floats = {0f, -0.1f, 1.1f, Float.NaN})
    void p0PrecisaEstarEntreZeroExclusivoEUm(float p0) {
        assertThatThrownBy(() -> new SpreadParameters(p0, 1f, 0.1f, 1f, 0.7f))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, -0.1f, 1.1f, Float.NaN})
    void fatorDiagonalPrecisaEstarEntreZeroExclusivoEUm(float fator) {
        assertThatThrownBy(() -> new SpreadParameters(0.5f, 1f, 0.1f, 1f, fator))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(floats = {-0.1f, Float.NaN})
    void sensibilidadesNaoPodemSerNegativas(float valor) {
        assertThatThrownBy(() -> new SpreadParameters(0.5f, valor, 0.1f, 1f, 0.7f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpreadParameters(0.5f, 1f, valor, 1f, 0.7f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpreadParameters(0.5f, 1f, 0.1f, valor, 0.7f))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
