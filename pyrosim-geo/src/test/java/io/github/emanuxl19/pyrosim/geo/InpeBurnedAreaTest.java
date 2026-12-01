package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class InpeBurnedAreaTest {

    @Test
    void enderecoDoMosaicoMensalDaColecao2() {
        assertThat(InpeBurnedArea.url(YearMonth.of(2026, 9))).isEqualTo(
                "https://dataserver-coids.inpe.br/queimadas/queimadas/area_queimada/colecao2/tif/2026_09_AQM_modis.tif");
    }

    @Test
    void focosDe2026VemEmCsvDireto() {
        assertThat(InpeFocos.monthlyCsvUrl(YearMonth.of(2026, 9))).isEqualTo(
                "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/Brasil/focos_mensal_br_202609.csv");
    }

    @Test
    void mosaicoQueAindaNaoSaiuViraNuloEOutroErroSobe() throws java.io.IOException {
        assertThat(InpeBurnedArea.ifPublished(() -> {
            throw new Downloads.NotFoundException("HTTP 404 ao baixar o mosaico");
        })).isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> InpeBurnedArea.ifPublished(() -> {
            throw new java.io.IOException("HTTP 500 ao baixar o mosaico");
        })).isInstanceOf(java.io.IOException.class).isNotInstanceOf(Downloads.NotFoundException.class);
    }
}
