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

    /** Dois puffs de idades diferentes em volta de (−3°, −60°), com decaimento, e uma grade de 41 × 31 pontos. */
    private static PuffModel doisPuffs() {
        var model = new PuffModel(uniform(0, 0), new PuffModel.Parameters(2000, 5e4, 4 * 86_400, 1500, 10 * 86_400));
        model.release(-3, -60, 1e9, 0);
        model.step(6 * 3600);
        model.release(-3.4, -59.5, 4e8, 0);
        model.step(3600);
        return model;
    }

    private static double[] faixa(double inicio, double passo, int n) {
        double[] v = new double[n];
        for (int i = 0; i < n; i++) {
            v[i] = inicio + i * passo;
        }
        return v;
    }

    @Test
    void aGradeDeUmaVezBateComAConcentracaoPontoAPontoNaLatitudeDoPuff() {
        var model = new PuffModel(uniform(0, 0), semDecaimento(5e4));
        model.release(-3, -60, 1e9, 0);
        model.step(3 * 3600);
        double[] longitudes = faixa(-61, 0.05, 41);
        double[] grade = new double[41];

        model.addConcentrationGrid(new double[] {-3}, longitudes, grade);

        // na linha do puff, o cosseno da linha é o do puff: a conta é a mesma
        for (int x = 0; x < 41; x++) {
            double ponto = model.concentration(-3, longitudes[x]);
            assertThat(grade[x]).as("x = " + x).isCloseTo(ponto, within(ponto * 1e-9 + 1e-30));
        }
    }

    @Test
    void foraDaLatitudeDoPuffAGradeFicaPertoDaConcentracaoPontoAPonto() {
        PuffModel model = doisPuffs();
        double[] latitudes = faixa(-4.5, 0.1, 31);
        double[] longitudes = faixa(-61.5, 0.1, 41);
        double[] grade = new double[31 * 41];

        model.addConcentrationGrid(latitudes, longitudes, grade);

        double pico = 0;
        for (double c : grade) {
            pico = Math.max(pico, c);
        }
        for (int y = 0; y < 31; y++) {
            for (int x = 0; x < 41; x++) {
                double ponto = model.concentration(latitudes[y], longitudes[x]);
                // a grade usa o cosseno da latitude do puff na distância em longitude; o ponto, a média dos dois: a
                // 1,5° do puff, o cosseno muda 0,1% e a exponencial, até 1% a 3σ; além de 6σ, os dois cortam (o ponto,
                // pela distância; a grade, pela coluna e pela linha)
                assertThat(grade[y * 41 + x]).as(y + ", " + x).isCloseTo(ponto, within(ponto * 1e-2 + pico * 1e-6));
            }
        }
    }

    @Test
    void aGradeSomaNoQueJaEstavaNela() {
        PuffModel model = doisPuffs();
        double[] latitudes = {-3.2, -3};
        double[] longitudes = {-60, -59.8, -59.6};
        double[] uma = new double[6];
        model.addConcentrationGrid(latitudes, longitudes, uma);
        double[] duas = new double[6];
        java.util.Arrays.fill(duas, 1);

        model.addConcentrationGrid(latitudes, longitudes, duas);

        for (int i = 0; i < 6; i++) {
            assertThat(duas[i]).isCloseTo(1 + uma[i], within(1e-12));
        }
    }

    @Test
    void gradeComMilharesDePuffsNaoDependeDaOrdemDosNucleos() {
        var model = new PuffModel(uniform(0, 0), semDecaimento(5e4));
        for (int i = 0; i < 10_000; i++) {
            model.release(-3 + (i % 100) * 0.01, -60 + (i / 100) * 0.01, 1e6 + i, 0);
        }
        model.step(3600);
        double[] latitudes = faixa(-3.5, 0.1, 11);
        double[] longitudes = faixa(-60.5, 0.1, 11);
        double[] a = new double[121];
        double[] b = new double[121];

        model.addConcentrationGrid(latitudes, longitudes, a);
        model.addConcentrationGrid(latitudes, longitudes, b);

        assertThat(b).containsExactly(a);
        assertThat(a[60]).isPositive();
    }

    @Test
    void gradeDeTamanhoErradoERecusada() {
        PuffModel model = doisPuffs();

        assertThatThrownBy(() -> model.addConcentrationGrid(new double[2], new double[3], new double[5]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCopiaComOMesmoVentoAndaIgualAoOriginalSemMexerNele() {
        PuffModel original = doisPuffs();
        double antes = original.concentration(-3, -60);
        double tempo = original.time();

        PuffModel copia = original.copy(uniform(5, 0));
        PuffModel gemea = original.copy(uniform(0, 0));
        copia.step(3600);
        gemea.step(3600);
        original.step(3600);

        // o original segue com o vento dele (parado), igual à cópia de vento parado; a outra cópia andou para leste
        assertThat(gemea.concentration(-3, -60)).isEqualTo(original.concentration(-3, -60));
        assertThat(gemea.size()).isEqualTo(original.size());
        assertThat(copia.longitude(0)).isCloseTo(original.longitude(0) + 5 * 3600 / (M * Math.cos(Math.toRadians(-3))),
                within(1e-6));
        assertThat(copia.time()).isEqualTo(tempo + 3600);
        assertThat(copia.mass(0)).isEqualTo(original.mass(0));
        assertThat(antes).isPositive();
    }

    @Test
    void soltarNaCopiaNaoApareceNoOriginal() {
        PuffModel original = doisPuffs();
        PuffModel copia = original.copy(uniform(0, 0));

        copia.release(-3, -58, 1e9, 1);

        assertThat(copia.size()).isEqualTo(original.size() + 1);
        assertThat(original.concentration(-3, -58)).isLessThan(copia.concentration(-3, -58));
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

    /** Vento que muda no espaço e no tempo: a retomada passa pelo ponto médio e pela interpolação. */
    private static WindField variavel() {
        return (lat, lon, t, out) -> {
            out[0] = 3 + Math.sin(lat * 7 + t / 5000);
            out[1] = -1 + Math.cos(lon * 5 - t / 7000);
        };
    }

    /** 37 puffs soltos a cada passo de meia hora, numerados a partir de {@code inicio}. */
    private static void soltaEAnda(PuffModel model, int passos, int inicio) {
        for (int s = 0; s < passos; s++) {
            for (int k = 0; k < 37; k++) {
                int i = inicio + s * 37 + k;
                model.release(-3 + (i % 50) * 0.02, -60 + (i % 23) * 0.03, 1e6 + i, i % 5);
            }
            model.step(1800);
        }
    }

    private static long bits(double v) {
        return Double.doubleToRawLongBits(v);
    }

    @Test
    void retomarDoEstadoGuardadoAndaIgualANaoTerParadoBitABit() {
        // puffs saem aos 6 h: a retomada também passa pela saída dos velhos
        var p = new PuffModel.Parameters(2000, 5e4, 4 * 86_400, 1500, 6 * 3600);
        var original = new PuffModel(variavel(), p);
        soltaEAnda(original, 20, 0);
        PuffModel.State estado = original.state();
        PuffModel retomado = PuffModel.resume(variavel(), p, estado);

        soltaEAnda(original, 15, 20 * 37);
        soltaEAnda(retomado, 15, 20 * 37);

        assertThat(bits(retomado.time())).isEqualTo(bits(original.time()));
        assertThat(retomado.size()).isEqualTo(original.size()).isPositive();
        for (int i = 0; i < original.size(); i++) {
            assertThat(bits(retomado.latitude(i))).as("latitude " + i).isEqualTo(bits(original.latitude(i)));
            assertThat(bits(retomado.longitude(i))).as("longitude " + i).isEqualTo(bits(original.longitude(i)));
            assertThat(bits(retomado.mass(i))).as("massa " + i).isEqualTo(bits(original.mass(i)));
            assertThat(bits(retomado.sigma(i))).as("largura " + i).isEqualTo(bits(original.sigma(i)));
        }
        double[] porEtiquetaOriginal = new double[5];
        double[] porEtiquetaRetomado = new double[5];
        assertThat(bits(retomado.concentration(-2.8, -59.5, porEtiquetaRetomado)))
                .isEqualTo(bits(original.concentration(-2.8, -59.5, porEtiquetaOriginal)));
        assertThat(porEtiquetaRetomado).containsExactly(porEtiquetaOriginal);
    }

    @Test
    void oEstadoEUmaCopiaQueNaoMudaComOModelo() {
        PuffModel model = doisPuffs();
        PuffModel.State estado = model.state();
        double idade = estado.ages()[0];

        model.step(3600);
        model.release(0, 0, 1, 0);
        estado.ages()[0] = -1;

        assertThat(estado.size()).isEqualTo(2);
        assertThat(estado.ages()[0]).isEqualTo(idade);
        assertThat(estado.time()).isEqualTo(7 * 3600);
    }

    @Test
    void retomarDeUmEstadoVazioAceitaPuffsNovos() {
        var p = new PuffModel.Parameters(2000, 5e4, 4 * 86_400, 1500, 10 * 86_400);
        PuffModel vazio = PuffModel.resume(uniform(0, 0), p, new PuffModel(uniform(0, 0), p).state());

        soltaEAnda(vazio, 40, 0);

        assertThat(vazio.size()).isEqualTo(40 * 37);
    }

    @Test
    void estadoComArraysDeTamanhosDiferentesERecusado() {
        assertThatThrownBy(() -> new PuffModel.State(0, new double[2], new double[2], new double[2], new double[1],
                new int[2])).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void comUmPuffSoAGradeEIgualBitABitDentroDe6SigmaEZeroFora() {
        var model = new PuffModel(uniform(0, 0), semDecaimento(5e4));
        model.release(-3, -60, 1e9, 0);
        model.step(2 * 3600);
        double sigma = model.sigma(0);
        double[] latitudes = faixa(-6, 0.05, 121);
        double[] longitudes = faixa(-63, 0.05, 121);
        double[] grade = new double[121 * 121];
        double[] referencia = new double[121 * 121];

        model.addConcentrationGrid(latitudes, longitudes, grade);
        model.addConcentrationGridPerPuff(latitudes, longitudes, referencia);

        double metrosPorLongitude = M * Math.cos(Math.toRadians(-3));
        int dentro = 0;
        int fora = 0;
        for (int y = 0; y < 121; y++) {
            for (int x = 0; x < 121; x++) {
                double dy = (latitudes[y] + 3) * M;
                double dx = (longitudes[x] + 60) * metrosPorLongitude;
                int k = y * 121 + x;
                if (dx * dx <= 36 * sigma * sigma && dy * dy <= 36 * sigma * sigma) {
                    assertThat(bits(grade[k])).as(y + ", " + x).isEqualTo(bits(referencia[k]));
                    dentro++;
                } else {
                    assertThat(grade[k]).as(y + ", " + x).isZero();
                    fora++;
                }
            }
        }
        assertThat(dentro).isPositive();
        assertThat(fora).isPositive();
    }

    @Test
    void aGradeEmBlocosFicaDentroDaToleranciaDaGradeDePuffEmPuff() {
        var model = new PuffModel(variavel(), new PuffModel.Parameters(2000, 5e4, 4 * 86_400, 1500, 10 * 86_400));
        // 9.100 puffs de idades diferentes, em 3 blocos; os da latitude 60 ficam longe a ponto de as linhas darem zero
        for (int s = 0; s < 70; s++) {
            for (int k = 0; k < 130; k++) {
                int i = s * 130 + k;
                double lat = k % 13 == 0 ? 60 : -6 + (i % 97) * 0.08;
                model.release(lat, -63 + (i % 89) * 0.07, 1e6 + 31.0 * i, i % 5);
            }
            model.step(1800);
        }
        double[] latitudes = faixa(-8, 0.15, 53);
        double[] longitudes = faixa(-65, 0.12, 67);
        double[] emBlocos = new double[53 * 67];
        double[] puffAPuff = new double[53 * 67];
        java.util.Arrays.fill(emBlocos, 0.25);
        java.util.Arrays.fill(puffAPuff, 0.25);

        model.addConcentrationGrid(latitudes, longitudes, emBlocos);
        model.addConcentrationGridPerPuff(latitudes, longitudes, puffAPuff);

        // a tolerância da fase 33, fixada antes da rodada: 10⁻⁶ do máximo da grade em cada ponto
        double maximo = java.util.Arrays.stream(puffAPuff).max().orElseThrow();
        for (int k = 0; k < emBlocos.length; k++) {
            assertThat(emBlocos[k]).as("ponto " + k).isCloseTo(puffAPuff[k], within(1e-6 * maximo));
        }
        assertThat(emBlocos[26 * 67 + 33]).isGreaterThan(0.25);
    }
}
