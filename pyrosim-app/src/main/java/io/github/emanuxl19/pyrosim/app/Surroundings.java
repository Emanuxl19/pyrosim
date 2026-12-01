package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.DetectionColumns;
import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import java.io.IOException;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;

/**
 * Os anéis em volta do quadro simulado: o de 300 km e, se pedido, o de 2.000 km (fase 22).
 *
 * @param far          o anel de 2.000 km; {@code null} sem ele
 * @param southAmerica se os focos vieram do arquivo da América do Sul; {@code false} antes de 2023, quando o INPE só
 *                     tem o do Brasil (os focos de fora do país faltam)
 */
record Surroundings(RegionalMap near, RegionalMap far, boolean southAmerica) {

    /** Monta os anéis e lê os focos do mês; sem mês, os anéis ficam sem focos. */
    static Surroundings load(GeoGrid detail, YearMonth month, boolean withFar) throws IOException {
        Month focos = month == null ? new Month(List.of(), List.of(), false) : read(detail, month, withFar);
        RegionalMap near = RegionalMap.load(RegionalMap.Ring.NEAR, focos.near());
        RegionalMap far = withFar ? RegionalMap.load(RegionalMap.Ring.FAR, focos.far()) : null;
        return new Surroundings(near, far, focos.southAmerica());
    }

    /** Os mesmos anéis com os focos de outro mês. */
    Surroundings withMonth(GeoGrid detail, YearMonth month) throws IOException {
        Month focos = read(detail, month, far != null);
        return new Surroundings(near.withDetections(focos.near()),
                far == null ? null : far.withDetections(focos.far()), focos.southAmerica());
    }

    /** Os anéis que existem, de dentro para fora. */
    List<RegionalMap> rings() {
        return far == null ? List.of(near) : List.of(near, far);
    }

    /** O anel mais de fora. */
    RegionalMap outermost() {
        return far != null ? far : near;
    }

    private record Month(List<FireDetection> near, List<FireDetection> far, boolean southAmerica) {
    }

    /**
     * Uma leitura só do arquivo do mês, com a caixa do anel mais de fora; os focos VIIRS, por ordem de hora. Usa o
     * arquivo da América do Sul (o anel de 2.000 km pega as Guianas, a Venezuela e a Bolívia); antes de 2023, o do
     * Brasil.
     */
    private static Month read(GeoGrid detail, YearMonth month, boolean withFar) throws IOException {
        Path file;
        boolean southAmerica = true;
        try {
            // o recorte do quadrado de 2.000 km (fase 23): serve aos dois anéis
            file = InpeFocos.monthlySouthAmerica(month, RegionalMap.Ring.FAR.grid);
        } catch (IOException e) {
            if (e.getMessage() == null || !e.getMessage().contains("HTTP 404")) {
                throw e;
            }
            file = InpeFocos.monthlyBrazil(month);
            southAmerica = false;
        }
        GeoGrid box = withFar ? RegionalMap.Ring.FAR.grid : RegionalMap.Ring.NEAR.grid;
        // em colunas de ponta a ponta (fase 36): o cache já guarda os focos assim, e a ordem e a divisão vão pelos índices
        DetectionColumns all = DetectionColumns.of(InpeFocos.read(file, box, InpeFocos.viirs())).sortedByTime();
        RegionalMap.Split split = RegionalMap.split(all, detail);
        return new Month(split.near(), split.far(), southAmerica);
    }
}
