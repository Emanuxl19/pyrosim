package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FociHeatTest {

    // 10 x 10 células de 4 km em volta de Manaus
    private final GeoGrid grade = new GeoGrid(-3.2, -59.94, 10, 10, 4000f);
    private final YearMonth novembro = YearMonth.of(2026, 11);

    private FireDetection foco(int dia, int x, int y, Float frp) {
        return new FireDetection(grade.latitudeOf(y), grade.longitudeOf(x), LocalDateTime.of(2026, 11, dia, 17, 0),
                "NOAA-21", "M" + x + "-" + y, frp);
    }

    private static boolean[] dias(int... ligados) {
        boolean[] d = new boolean[30];
        for (int i : ligados) {
            d[i] = true;
        }
        return d;
    }

    @Test
    void celulaComFocoNoFiltroGuardaAContagemEOBrilhoNoEstado() {
        var heat = new FociHeat(grade, List.of(foco(3, 2, 1, 5f), foco(3, 2, 1, 9f), foco(5, 2, 1, 1f),
                foco(5, 7, 8, null)), novembro);
        byte[] base = new byte[100];
        base[0] = 3;
        base[1 * 10 + 2] = 3;

        // dias 0 a 4 aparecem (até o dia 4, que é o índice 4 = 5/11), e o dia 4 brilha
        byte[] estado = heat.state(base, dias(0, 1, 2, 3, 4), dias(4));

        assertThat(estado[1 * 10 + 2] & 0xFF).as("3 focos, um deles hoje")
                .isEqualTo(FociHeat.HEAT | FociHeat.GLOW | 3);
        assertThat(estado[8 * 10 + 7] & 0xFF).as("1 foco, hoje").isEqualTo(FociHeat.HEAT | FociHeat.GLOW | 1);
        assertThat(estado[0]).as("sem foco, a água continua").isEqualTo((byte) 3);
        assertThat(estado[5]).isZero();
        assertThat(base[1 * 10 + 2]).as("a base não muda").isEqualTo((byte) 3);

        // só até o dia 3/11 (índice 2): os dois do dia 3 aparecem, com brilho se o dia 3 é o de hoje; os do 5 somem
        byte[] antes = heat.state(base, dias(0, 1, 2), dias(2));
        assertThat(antes[1 * 10 + 2] & 0xFF).isEqualTo(FociHeat.HEAT | FociHeat.GLOW | 2);
        assertThat(heat.state(base, dias(0, 1, 2), dias(1))[1 * 10 + 2] & 0xFF).isEqualTo(FociHeat.HEAT | 2);
        assertThat(antes[8 * 10 + 7]).isZero();
    }

    @Test
    void contagemParaEmSessentaETresEOMaisForteVemDoFiltro() {
        List<FireDetection> focos = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            focos.add(foco(1 + i % 2, 4, 4, (float) i));
        }
        focos.add(foco(20, 4, 4, 500f));
        // um foco de outubro na mesma célula não entra: o mês é novembro
        focos.add(new FireDetection(grade.latitudeOf(4), grade.longitudeOf(4), LocalDateTime.of(2026, 10, 31, 17, 0),
                "NOAA-21", "outubro", 900f));
        var heat = new FociHeat(grade, focos, novembro);
        int celula = 4 * 10 + 4;

        assertThat(heat.state(new byte[100], dias(0, 1), dias())[celula] & 0xFF).isEqualTo(FociHeat.HEAT | 63);
        assertThat(heat.count(celula, dias(0, 1))).isEqualTo(70);
        assertThat(heat.count(celula, dias(0))).isEqualTo(35);
        assertThat(heat.strongest(celula, dias(0, 1)).frp()).isEqualTo(69f);
        assertThat(heat.strongest(celula, dias(19)).frp()).isEqualTo(500f);
        assertThat(heat.strongest(celula, dias(5))).isNull();
        assertThat(heat.count(0, dias(0, 1))).isZero();
        assertThat(heat.lastDay()).as("o último dia com foco, 20/11").isEqualTo(19);
        // só os focos de novembro, em colunas (fase 36), na ordem da lista
        assertThat(heat.detections()).isInstanceOf(io.github.emanuxl19.pyrosim.geo.DetectionColumns.class)
                .hasSize(71).containsExactlyElementsOf(focos.subList(0, 71));
    }

    @Test
    void estadoSoERefeitoQuandoOsDiasMudam() {
        var heat = new FociHeat(grade, List.of(foco(3, 2, 1, 5f)), novembro);
        byte[] base = new byte[100];

        assertThat(heat.stateIfChanged(base, dias(0, 1, 2), dias(2))).isNotNull();
        assertThat(heat.stateIfChanged(base, dias(0, 1, 2), dias(2))).isNull();
        assertThat(heat.stateIfChanged(base, dias(0, 1, 2, 3), dias(3))).isNotNull();
        assertThat(heat.stateIfChanged(base, dias(0, 1, 2, 3), dias(2))).as("só o brilho mudou").isNotNull();
    }

    @Test
    void diasDoFiltroSaemDoProprioFiltro() {
        ViewFilter filtro = new ViewFilter(30);

        boolean[][] ate = FociHeat.days(filtro, 30, 4, false, 24);
        assertThat(ate[0]).isEqualTo(dias(0, 1, 2, 3, 4));
        assertThat(ate[1]).isEqualTo(dias(4));
        assertThat(FociHeat.days(filtro, 30, 4, true, 24)[1]).as("no fim, brilha o último dia com foco")
                .isEqualTo(dias(24));
        filtro.setMode(ViewFilter.Mode.ONE_DAY, 7);
        assertThat(FociHeat.days(filtro, 30, 4, false, 24)[0]).isEqualTo(dias(7));
    }
}
