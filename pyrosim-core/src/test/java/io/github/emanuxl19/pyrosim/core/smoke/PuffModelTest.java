package io.github.emanuxl19.pyrosim.core.smoke;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class PuffModelTest {

    private static final double M = PuffModel.METERS_PER_DEGREE;

    /** Vento igual em todo lugar e toda hora. */
    private static WindField uniform(double east, double north) {
        return (lat, lon, t, out) -> {
            out[0] = east;
            out[1] = north;
        };
    }

    private static PuffModel.Parameters semDecaimento(double k) {
        return new PuffModel.Parameters(2000, k, Double.POSITIVE_INFINITY, 1500, 10 * 86_400);
    }

    @Test
    void puffAndaComOVentoUniforme() {
        var model = new PuffModel(uniform(10, -5), semDecaimento(0));
        model.release(0, -60, 1000, 0);

        for (int i = 0; i < 6; i++) {
            model.step(600);
        }

        // 1 h: 36 km para leste e 18 km para sul, no equador
        // o puff também desce 0,16°, onde o grau de longitude é 4 milionésimos mais curto
        assertThat(model.longitude(0)).isCloseTo(-60 + 36_000 / M, within(1e-6));
        assertThat(model.latitude(0)).isCloseTo(-18_000 / M, within(1e-9));
        assertThat(model.time()).isEqualTo(3600);
        assertThat(model.mass(0)).as("sem decaimento").isEqualTo(1000);
    }

    @Test
    void longeDoEquadorOGrauDeLongitudeEMaisCurto() {
        var model = new PuffModel(uniform(10, 0), semDecaimento(0));
        model.release(-60, 0, 1, 0);

        model.step(3600);

        assertThat(model.longitude(0)).as("cos 60° = 0,5").isCloseTo(36_000 / (M * 0.5), within(1e-3));
    }

    @Test
    void pontoMedioSegueOVentoQueMudaNoCaminho() {
        // vento para leste que cresce para norte, e vento para norte constante: o ponto médio pega o vento do meio
        WindField shear = (lat, lon, t, out) -> {
            out[0] = 10 * lat;
            out[1] = 1;
        };
        var model = new PuffModel(shear, semDecaimento(0));
        model.release(0, 0, 1, 0);
        double dt = 1000;

        model.step(dt);

        double midLatitude = 0.5 * dt / M;
        assertThat(model.longitude(0)).isCloseTo(10 * midLatitude * dt / M, within(1e-10));
    }

    @Test
    void larguraCresceComADifusaoEMassaCaiComOTempoDeVida() {
        var p = new PuffModel.Parameters(2000, 5e4, 86_400, 1500, 10 * 86_400);
        var model = new PuffModel(uniform(0, 0), p);
        model.release(0, 0, 100, 0);

        model.step(86_400);

        assertThat(model.sigma(0) * model.sigma(0)).isCloseTo(2000.0 * 2000 + 2 * 5e4 * 86_400, within(1e-3));
        assertThat(model.mass(0)).isCloseTo(100 * Math.exp(-1), within(1e-9));
    }

    @Test
    void concentracaoEADaGaussianaNaCamadaDeMistura() {
        var model = new PuffModel(uniform(0, 0), semDecaimento(0));
        model.release(0, 0, 1e6, 0);
        double s = 2000;
        double peak = 1e6 / (2 * Math.PI * s * s * 1500);

        assertThat(model.concentration(0, 0)).isCloseTo(peak, within(peak * 1e-12));
        // 3 km a leste: e^(-d²/2σ²)
        assertThat(model.concentration(0, 3000 / M)).isCloseTo(peak * Math.exp(-9.0 / 8), within(peak * 1e-6));
        assertThat(model.concentration(0, 1)).as("a 111 km, nada").isZero();
    }

    @Test
    void puffPassaPeloReceptorNaHoraCertaEOTotalBateComAFormula() {
        // vento de 5 m/s para leste, receptor 50 km a leste: o pico chega em 10.000 s, e a integral no tempo de
        // C dt vale m / (sqrt(2π) σ H u) quando σ quase não muda na passagem
        var model = new PuffModel(uniform(5, 0), semDecaimento(0));
        model.release(0, 0, 1e6, 0);
        double receptorLon = 50_000 / M;
        double best = 0;
        double bestTime = 0;
        double integral = 0;
        double dt = 60;
        for (int i = 0; i < 400; i++) {
            model.step(dt);
            double c = model.concentration(0, receptorLon);
            integral += c * dt;
            if (c > best) {
                best = c;
                bestTime = model.time();
            }
        }

        assertThat(bestTime).isCloseTo(10_000, within(60.0));
        assertThat(integral).isCloseTo(1e6 / (Math.sqrt(2 * Math.PI) * 2000 * 1500 * 5), within(integral * 1e-3));
    }

    @Test
    void milharesDePuffsCabemEMantemCadaUmOSeu() {
        var model = new PuffModel(uniform(0, 0), semDecaimento(0));
        for (int i = 0; i < 3000; i++) {
            model.release(i * 1e-4, 0, i, i % 3);
        }

        assertThat(model.size()).isEqualTo(3000);
        assertThat(model.mass(2999)).isEqualTo(2999);
        assertThat(model.latitude(1500)).isCloseTo(0.15, within(1e-12));
        assertThat(model.mass(0)).isZero();
    }

    @Test
    void parametrosForaDoDominioSaoRecusados() {
        assertThatThrownBy(() -> new PuffModel.Parameters(0, 1, 1, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PuffModel.Parameters(1, -1, 1, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PuffModel.Parameters(1, 1, 0, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PuffModel.Parameters(1, 1, 1, 0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PuffModel.Parameters(1, 1, 1, 1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new PuffModel.Parameters(1, 0, 1, 1, 1).diffusivity()).as("difusão zero vale").isZero();
    }

    @Test
    void puffVelhoSaiEContagemPorEtiquetaSomaOTotal() {
        var p = new PuffModel.Parameters(2000, 0, Double.POSITIVE_INFINITY, 1500, 7200);
        var model = new PuffModel(uniform(0, 0), p);
        model.release(0, 0, 10, 2);
        model.step(3600);
        model.release(0, 1000 / M, 30, 5);
        double[] porEtiqueta = new double[8];

        double total = model.concentration(0, 0, porEtiqueta);

        assertThat(porEtiqueta[2] + porEtiqueta[5]).isCloseTo(total, within(total * 1e-12));
        assertThat(porEtiqueta[5]).isGreaterThan(porEtiqueta[2]);
        assertThat(model.size()).isEqualTo(2);
        model.step(3600);
        assertThat(model.size()).as("o primeiro passou de 2 h").isEqualTo(1);
        assertThat(model.mass(0)).isEqualTo(30);
    }
}
