package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.YearMonth;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

class LocalCountsTest {

    private static final int YEARS = LocalCounts.TEST - LocalCounts.FIRST + 1;
    /** Dias da estação (de 1º de agosto) em que setembro e outubro começam. */
    private static final int SEPTEMBER = 31;
    private static final int OCTOBER = 61;

    /**
     * Uma estação por ano de 2004 a 2026: os focos do mês caem todos no primeiro dia dele, e a média de 30 dias do
     * fator ([1]) no dia antes do mês é a dada.
     */
    private static LocalCounts local(IntToDoubleFunction september, IntToDoubleFunction october,
                                     IntToDoubleFunction beforeSeptember, IntToDoubleFunction beforeOctober) {
        double[][] counts = new double[YEARS][RegionalCounts.SEASON_DAYS];
        double[][][] features = new double[YEARS][RegionalCounts.SEASON_DAYS][];
        for (int y = 0; y < YEARS; y++) {
            for (int d = 0; d < RegionalCounts.SEASON_DAYS; d++) {
                features[y][d] = new double[5];
            }
            counts[y][SEPTEMBER] = september.applyAsDouble(y);
            counts[y][OCTOBER] = october.applyAsDouble(y);
            features[y][SEPTEMBER - 1][1] = beforeSeptember.applyAsDouble(y);
            features[y][OCTOBER - 1][1] = beforeOctober.applyAsDouble(y);
        }
        return new LocalCounts(new SeasonTable(LocalCounts.FIRST, counts, features));
    }

    @Test
    void climatologiaEhAMediaDoMesNosOutrosAnosSemOAnoDeTeste() {
        // setembro de cada ano tem tantos focos quanto o índice do ano (2004 = 0, ..., 2026 = 22)
        var local = local(y -> y, y -> 100, y -> 0, y -> 0);

        // 2010 é o índice 6; ficam de fora 2010 e 2026: (0 + 1 + ... + 21 - 6) / 21
        assertThat(local.climatologyAqua(YearMonth.of(2010, 9))).isCloseTo((231.0 - 6) / 21, within(1e-12));
        assertThat(local.climatologyAqua(YearMonth.of(2010, 10))).isCloseTo(100, within(1e-12));
    }

    @Test
    void fatorAnteriorEhAMediaDe30DiasNoDiaAntesDoMes() {
        var local = local(y -> 0, y -> 0, y -> 1 + y / 10.0, y -> 2 + y / 10.0);

        assertThat(local.previousFactor(YearMonth.of(2010, 9))).isCloseTo(1.6, within(1e-12));
        assertThat(local.previousFactor(YearMonth.of(2010, 10))).isCloseTo(2.6, within(1e-12));
        assertThatThrownBy(() -> local.previousFactor(YearMonth.of(2010, 8)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void persistenciaAjustaSetembroEOutubroSemOAnoNemOTeste() {
        // focos = exp(0,5 - 1,5 x) sem ruído, com x o fator dos 30 dias antes; 2010 (índice 6) e 2026 são lixo
        IntToDoubleFunction xSep = y -> 0.8 + 0.07 * y;
        IntToDoubleFunction xOct = y -> 1.9 - 0.05 * y;
        IntToDoubleFunction sep = y -> y == 6 ? 1000 : y == YEARS - 1 ? 500 : Math.exp(0.5 - 1.5 * xSep.applyAsDouble(y));
        IntToDoubleFunction oct = y -> y == 6 ? 0 : y == YEARS - 1 ? 500 : Math.exp(0.5 - 1.5 * xOct.applyAsDouble(y));
        var local = local(sep, oct, xSep, xOct);

        assertThat(local.persistenceAqua(YearMonth.of(2010, 9)))
                .isCloseTo(Math.exp(0.5 - 1.5 * xSep.applyAsDouble(6)), within(1e-8));
        assertThat(local.persistenceAqua(YearMonth.of(2010, 10)))
                .isCloseTo(Math.exp(0.5 - 1.5 * xOct.applyAsDouble(6)), within(1e-8));
    }

    @Test
    void persistenciaComContagensRuidosasZeraOEscoreDeSetembroEOutubro() {
        // no máximo da verossimilhança, soma de (y - mu) = 0 e soma de (y - mu) x = 0 nos meses de treino
        IntToDoubleFunction xSep = y -> 0.9 + 0.05 * (y % 7);
        IntToDoubleFunction xOct = y -> 1.2 + 0.08 * (y % 5);
        var local = local(y -> (y * 7) % 11, y -> (y * 5) % 13, xSep, xOct);
        var fit = local.persistenceFit(2010);

        double score = 0;
        double scoreTimesX = 0;
        for (int year = LocalCounts.FIRST; year < LocalCounts.TEST; year++) {
            if (year != 2010) {
                for (int m = 9; m <= 10; m++) {
                    YearMonth month = YearMonth.of(year, m);
                    double x = local.previousFactor(month);
                    double residual = local.monthAqua(month) - fit.predict(new double[] {x});
                    score += residual;
                    scoreTimesX += residual * x;
                }
            }
        }
        assertThat(score).isCloseTo(0, within(1e-8));
        assertThat(scoreTimesX).isCloseTo(0, within(1e-8));
    }

    @Test
    void previsaoDiariaCobreOsDiasDoMes() {
        var local = local(y -> 3, y -> 3, y -> 0, y -> 0);

        assertThat(local.dailyAqua(YearMonth.of(2010, 9), new int[] {})).hasSize(30);
        assertThat(local.dailyAqua(YearMonth.of(2010, 10), new int[] {})).hasSize(31);
        // só intercepto: 6 focos por estação de 92 dias, o mesmo em todo dia
        assertThat(local.dailyAqua(YearMonth.of(2010, 9), new int[] {})[0]).isCloseTo(6.0 / 92, within(1e-9));
        assertThat(local.constantAqua(YearMonth.of(2010, 9))).isCloseTo(30 * 6.0 / 92, within(1e-9));
    }
}
