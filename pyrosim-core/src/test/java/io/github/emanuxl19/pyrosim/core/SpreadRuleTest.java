package io.github.emanuxl19.pyrosim.core;

import static io.github.emanuxl19.pyrosim.core.CellState.BURNED;
import static io.github.emanuxl19.pyrosim.core.CellState.BURNING;
import static io.github.emanuxl19.pyrosim.core.CellState.NON_BURNABLE;
import static io.github.emanuxl19.pyrosim.core.SpreadRule.neighborProbability;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SpreadRuleTest {

    private static final Offset<Float> TOLERANCIA = within(1e-6f);

    // valores redondos para conferir na mão: p0 0,4; alpha 1; kWind 0,1 s/m; kSlope 2; fator diagonal 0,7
    private static final SpreadParameters PARAMS = new SpreadParameters(0.4f, 1f, 0.1f, 2f, 0.7f);

    private static final float RAIZ_DE_2 = (float) Math.sqrt(2);

    @Nested
    class UmVizinho {

        @Test
        void semVentoESemDecliveValeP0VezesCombustivelVezesSecura() {
            float p = neighborProbability(0.8f, 0.25f, 0f, 0f, false, PARAMS);

            assertThat(p).isCloseTo(0.4f * 0.8f * 0.75f, TOLERANCIA);
        }

        @Test
        void alphaControlaASensibilidadeAUmidade() {
            var params = new SpreadParameters(0.4f, 2f, 0.1f, 2f, 0.7f);

            float p = neighborProbability(1f, 0.5f, 0f, 0f, false, params);

            assertThat(p).isCloseTo(0.4f * 0.25f, TOLERANCIA);
        }

        @Test
        void combustivelEncharcadoNaoQueima() {
            assertThat(neighborProbability(1f, 1f, 5f, 0.5f, false, PARAMS)).isZero();
        }

        @Test
        void semCombustivelNaoQueima() {
            assertThat(neighborProbability(0f, 0f, 5f, 0.5f, false, PARAMS)).isZero();
        }

        @Test
        void ventoAFavorAumentaEVentoContraDiminui() {
            float semVento = neighborProbability(0.5f, 0.2f, 0f, 0f, false, PARAMS);
            float aFavor = neighborProbability(0.5f, 0.2f, 5f, 0f, false, PARAMS);
            float contra = neighborProbability(0.5f, 0.2f, -5f, 0f, false, PARAMS);

            assertThat(aFavor).isCloseTo(semVento * (float) Math.exp(0.1 * 5), TOLERANCIA);
            assertThat(contra).isCloseTo(semVento * (float) Math.exp(-0.1 * 5), TOLERANCIA);
        }

        @Test
        void subidaAumentaEDescidaDiminui() {
            float plano = neighborProbability(0.5f, 0.2f, 0f, 0f, false, PARAMS);
            float subida = neighborProbability(0.5f, 0.2f, 0f, 0.3f, false, PARAMS);
            float descida = neighborProbability(0.5f, 0.2f, 0f, -0.3f, false, PARAMS);

            assertThat(subida).isCloseTo(plano * (float) Math.exp(2 * 0.3), TOLERANCIA);
            assertThat(descida).isCloseTo(plano * (float) Math.exp(-2 * 0.3), TOLERANCIA);
        }

        @Test
        void resultadoNuncaPassaDeUm() {
            assertThat(neighborProbability(1f, 0f, 100f, 0f, false, PARAMS)).isEqualTo(1f);
        }

        @Test
        void fatorDiagonalEntraAntesDoLimite() {
            float ortogonal = neighborProbability(0.5f, 0.2f, 0f, 0f, false, PARAMS);
            float diagonal = neighborProbability(0.5f, 0.2f, 0f, 0f, true, PARAMS);

            assertThat(diagonal).isCloseTo(0.7f * ortogonal, TOLERANCIA);
            // com vento forte a diagonal também satura em 1, em vez de parar em 0,7
            assertThat(neighborProbability(1f, 0f, 100f, 0f, true, PARAMS)).isEqualTo(1f);
        }
    }

    @Nested
    class NaGrade {

        // 5x5, plano, células de 10 m, combustível 0,5 e umidade 0,2
        private final Landscape terreno = Landscape.flat(5, 5, 10f, 0.5f, 0.2f);
        private final byte[] estado = terreno.initialState();
        private final float semVentoPlano = neighborProbability(0.5f, 0.2f, 0f, 0f, false, PARAMS);

        private void emChamas(int x, int y) {
            estado[terreno.index(x, y)] = BURNING;
        }

        private float ignicao(int x, int y, Weather tempo) {
            return SpreadRule.ignitionProbability(x, y, estado, terreno, tempo, PARAMS);
        }

        @Test
        void semVizinhoEmChamasAProbabilidadeEhZero() {
            emChamas(4, 4);

            assertThat(ignicao(1, 1, Weather.calm())).isZero();
        }

        @Test
        void vizinhoQueJaQueimouNaoPropaga() {
            estado[terreno.index(2, 2)] = BURNED;

            assertThat(ignicao(1, 2, Weather.calm())).isZero();
        }

        @Test
        void celulaQueNaoEstaIntactaNaoPegaFogo() {
            emChamas(2, 2);
            estado[terreno.index(1, 2)] = BURNED;
            estado[terreno.index(3, 2)] = NON_BURNABLE;
            emChamas(2, 3);

            assertThat(ignicao(1, 2, Weather.calm())).isZero();
            assertThat(ignicao(3, 2, Weather.calm())).isZero();
            assertThat(ignicao(2, 3, Weather.calm())).isZero();
        }

        @Test
        void umVizinhoOrtogonalSemVentoNemDeclive() {
            emChamas(1, 2);

            assertThat(ignicao(2, 2, Weather.calm())).isCloseTo(semVentoPlano, TOLERANCIA);
        }

        @Test
        void usaCombustivelEUmidadeDaCelulaCandidata() {
            emChamas(1, 2);
            terreno.setFuel(2, 2, 1f);
            terreno.setMoisture(2, 2, 0f);

            float esperado = neighborProbability(1f, 0f, 0f, 0f, false, PARAMS);
            assertThat(ignicao(2, 2, Weather.calm())).isCloseTo(esperado, TOLERANCIA);
        }

        @Test
        void ventoParaLesteFavoreceACelulaALesteDoFogo() {
            emChamas(2, 2);
            var ventoLeste = new Weather(5f, 0f);

            float aLeste = ignicao(3, 2, ventoLeste);
            float aOeste = ignicao(1, 2, ventoLeste);

            assertThat(aLeste).isGreaterThan(aOeste);
            assertThat(aLeste).isCloseTo(neighborProbability(0.5f, 0.2f, 5f, 0f, false, PARAMS), TOLERANCIA);
            assertThat(aOeste).isCloseTo(neighborProbability(0.5f, 0.2f, -5f, 0f, false, PARAMS), TOLERANCIA);
        }

        @Test
        void yCresceParaONorte() {
            emChamas(2, 2);
            var ventoNorte = new Weather(0f, 5f);

            assertThat(ignicao(2, 3, ventoNorte)).isGreaterThan(ignicao(2, 1, ventoNorte));
        }

        @Test
        void ventoEmVizinhoDiagonalUsaOVetorUnitario() {
            emChamas(1, 1); // a sudoeste de (2, 2)
            var ventoLeste = new Weather(4f, 0f);

            float esperado = neighborProbability(0.5f, 0.2f, 4f / RAIZ_DE_2, 0f, true, PARAMS);
            assertThat(ignicao(2, 2, ventoLeste)).isCloseTo(esperado, TOLERANCIA);
        }

        @Test
        void fogoSobeOMorroMaisFacilDoQueDesce() {
            emChamas(2, 2);
            terreno.setElevation(3, 2, 5f);
            terreno.setElevation(1, 2, -5f);

            assertThat(ignicao(3, 2, Weather.calm())).isGreaterThan(ignicao(1, 2, Weather.calm()));
        }

        @Test
        void declividadeUsaADistanciaHorizontalReal() {
            emChamas(2, 2);
            terreno.setElevation(3, 2, 5f); // ortogonal: sobe 5 m em 10 m
            terreno.setElevation(3, 3, 5f); // diagonal: sobe 5 m em 10·√2 m

            float ortogonal = neighborProbability(0.5f, 0.2f, 0f, 0.5f, false, PARAMS);
            float diagonal = neighborProbability(0.5f, 0.2f, 0f, 5f / (10f * RAIZ_DE_2), true, PARAMS);
            assertThat(ignicao(3, 2, Weather.calm())).isCloseTo(ortogonal, TOLERANCIA);
            assertThat(ignicao(3, 3, Weather.calm())).isCloseTo(diagonal, TOLERANCIA);
        }

        @Test
        void variosVizinhosEmChamasCombinamComoTentativasIndependentes() {
            emChamas(1, 2);
            emChamas(3, 2);

            float esperado = 1f - (1f - semVentoPlano) * (1f - semVentoPlano);
            assertThat(ignicao(2, 2, Weather.calm())).isCloseTo(esperado, TOLERANCIA);
        }

        @Test
        void celulasNosCantosNaoOlhamParaForaDaGrade() {
            emChamas(1, 0);
            emChamas(4, 3);

            assertThat(ignicao(0, 0, Weather.calm())).isCloseTo(semVentoPlano, TOLERANCIA);
            assertThat(ignicao(4, 4, Weather.calm())).isCloseTo(semVentoPlano, TOLERANCIA);
        }

        @Test
        void naoAlteraOEstado() {
            emChamas(1, 2);
            byte[] antes = estado.clone();

            ignicao(2, 2, new Weather(3f, -2f));

            assertThat(estado).containsExactly(antes);
        }

        @Test
        void fatorDeUmidadeDoTempoMultiplicaAUmidadeDaCelulaAteUm() {
            emChamas(1, 2);
            float metade = neighborProbability(0.5f, 0.1f, 0f, 0f, false, PARAMS);
            float encharcado = neighborProbability(0.5f, 1f, 0f, 0f, false, PARAMS);

            assertThat(SpreadRule.ignitionProbability(2, 2, estado, terreno, new Weather(0f, 0f, 0.5f), PARAMS))
                    .isCloseTo(metade, TOLERANCIA);
            // 0,2 x 6 = 1,2, limitado a 1: encharcado
            assertThat(SpreadRule.ignitionProbability(2, 2, estado, terreno, new Weather(0f, 0f, 6f), PARAMS))
                    .isCloseTo(encharcado, TOLERANCIA);
        }
    }
}
