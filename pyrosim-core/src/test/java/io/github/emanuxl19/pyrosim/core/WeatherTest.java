package io.github.emanuxl19.pyrosim.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class WeatherTest {

    @Test
    void semFatorDeUmidadeEleVale1() {
        assertThat(new Weather(3f, -1f).moistureFactor()).isEqualTo(1f);
        assertThat(Weather.calm()).isEqualTo(new Weather(0f, 0f, 1f));
    }

    @Test
    void fatorDeUmidadeNegativoOuInvalidoEhRecusado() {
        assertThatThrownBy(() -> new Weather(0f, 0f, -0.1f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Weather(0f, 0f, Float.NaN)).isInstanceOf(IllegalArgumentException.class);
    }
}
