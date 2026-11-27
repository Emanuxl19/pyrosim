package io.github.emanuxl19.pyrosim.core.smoke;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class LatticeWindTest {

    // grade de 3 linhas (latitudes -4, -2, 0) por 4 colunas (longitudes -62, -60, -58, -56), 3 horas
    private static final int ROWS = 3;
    private static final int COLUMNS = 4;

    /** Campo linear no espaço e no tempo: a interpolação bilinear e linear tem de voltar exata. */
    private static double east(double lat, double lon, double hours) {
        return 1.5 + 0.25 * lon - 0.5 * lat + 2 * hours;
    }

    private static double north(double lat, double lon, double hours) {
        return -3 + 0.1 * lon + 0.75 * lat - hours;
    }

    private static LatticeWind linear() {
        float[][] e = new float[3][ROWS * COLUMNS];
        float[][] n = new float[3][ROWS * COLUMNS];
        for (int h = 0; h < 3; h++) {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLUMNS; c++) {
                    double lat = -4 + 2 * r;
                    double lon = -62 + 2 * c;
                    e[h][r * COLUMNS + c] = (float) east(lat, lon, h);
                    n[h][r * COLUMNS + c] = (float) north(lat, lon, h);
                }
            }
        }
        return new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, e, n);
    }

    @Test
    void campoLinearVoltaExatoEntreOsPontosEAsHoras() {
        LatticeWind wind = linear();
        double[] out = new double[2];

        for (double[] p : new double[][] {{-3.3, -61.1, 0.25}, {-0.5, -56.2, 1.9}, {-2, -60, 1}, {-1.01, -57.5, 0.6}}) {
            wind.at(p[0], p[1], p[2] * 3600, out);

            assertThat(out[0]).isCloseTo(east(p[0], p[1], p[2]), within(1e-5));
            assertThat(out[1]).isCloseTo(north(p[0], p[1], p[2]), within(1e-5));
        }
    }

    @Test
    void foraDaGradeEDasHorasValeABorda() {
        LatticeWind wind = linear();
        double[] out = new double[2];

        wind.at(5, -70, -1000, out);
        assertThat(out[0]).as("canto noroeste, hora 0").isCloseTo(east(0, -62, 0), within(1e-5));
        wind.at(-9, -50, 99 * 3600, out);
        assertThat(out[1]).as("canto sudeste, última hora").isCloseTo(north(-4, -56, 2), within(1e-5));
    }

    @Test
    void tamanhosErradosSaoRecusados() {
        assertThatThrownBy(() -> new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, new float[2][ROWS * COLUMNS],
                new float[3][ROWS * COLUMNS]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, new float[1][5], new float[1][5]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, new float[1][ROWS * COLUMNS],
                new float[1][5]))
                .as("só a componente norte com o tamanho errado").isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, new float[0][], new float[0][]))
                .as("sem nenhum instante").isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void gradeGuardaUmaCopiaDoVento() {
        float[][] east = new float[2][ROWS * COLUMNS];
        float[][] north = new float[2][ROWS * COLUMNS];
        var wind = new LatticeWind(-4, -62, 2, ROWS, COLUMNS, 3600, east, north);
        east[0][0] = 99;
        double[] out = new double[2];

        wind.at(-4, -62, 0, out);

        assertThat(out[0]).as("mudar o array depois não muda o vento").isZero();
        assertThat(wind.instants()).isEqualTo(2);
    }
}
