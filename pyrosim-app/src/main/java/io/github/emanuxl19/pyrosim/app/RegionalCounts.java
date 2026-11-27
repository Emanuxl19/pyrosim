package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.geo.FireDetection;
import io.github.emanuxl19.pyrosim.geo.GeoGrid;
import io.github.emanuxl19.pyrosim.geo.HansenLoss;
import io.github.emanuxl19.pyrosim.geo.InpeFocos;
import io.github.emanuxl19.pyrosim.geo.LandCoverRaster;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Focos VIIRS de agosto a novembro e perda de floresta do Global Forest Change em blocos de 15,36 km, o tamanho da
 * grade de Careiro, numa região a leste de Manaus. O bloco de Careiro é exatamente a grade da simulação.
 * <p>
 * Só entram os satélites presentes em todos os anos ({@link InpeFocos#viirsNppNoaa20()}): o NOAA-21 aparece nos
 * arquivos depois de 2023 e inflaria as contagens recentes. As variáveis de uma estação usam só o que se sabe antes
 * de agosto dela: os focos da estação anterior e a perda de floresta até o ano anterior.
 */
final class RegionalCounts {

    /** Colunas de blocos a partir de Careiro, para leste (Careiro fica na borda oeste da peça 00N_060W). */
    static final int COLUMNS = 25;
    /** Linhas de blocos ao norte e ao sul de Careiro. */
    static final int HALF_ROWS = 12;
    static final int ROWS = 2 * HALF_ROWS + 1;
    static final int FIRST_SEASON = 2022;
    static final int LAST_SEASON = 2026;
    static final List<Integer> TRAIN = List.of(2023, 2024, 2025);
    static final int TEST = 2026;
    /** Variáveis do modelo de perda: a do ano anterior [1] e a acumulada [2]; a [0] é a persistência. */
    static final int[] LOSS_MODEL = {1, 2};

    final int careiroBlock = HALF_ROWS * COLUMNS;
    final String description;
    private final double[][][] focos; // [estação][mês de agosto a novembro][bloco]
    private final double[][] loss;    // [bloco][ano - 2000]

    private RegionalCounts(String description, double[][][] focos, double[][] loss) {
        this.description = description;
        this.focos = focos;
        this.loss = loss;
    }

    /** Caixa em latitude e longitude. */
    record Box(double south, double north, double west, double east) {
        boolean contains(double latitude, double longitude) {
            return latitude >= south && latitude < north && longitude >= west && longitude < east;
        }
    }

    /** A região dos blocos: Careiro na borda oeste, {@value #HALF_ROWS} linhas ao norte e ao sul. */
    static Box region() {
        GeoGrid careiro = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f);
        double blockLat = careiro.north() - careiro.south();
        double blockLon = careiro.east() - careiro.west();
        return new Box(careiro.south() - HALF_ROWS * blockLat, careiro.north() + HALF_ROWS * blockLat, careiro.west(),
                careiro.east() + (COLUMNS - 1) * blockLon);
    }

    /** Último ano com arquivo anual do satélite de referência; depois dele, o AQUA sai dos arquivos mensais. */
    static final int LAST_REFERENCE_YEAR = 2025;
    /** De 1º de agosto a 31 de outubro: a estação das fases 9 e 10, completa em todos os anos. */
    static final int SEASON_DAYS = 92;

    /** A grade de Careiro como caixa: o bloco de Careiro. */
    static Box careiro() {
        GeoGrid careiro = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f);
        return new Box(careiro.south(), careiro.north(), careiro.west(), careiro.east());
    }

    /** Focos do satélite de referência (AQUA_M-T) na região em cada dia de agosto a outubro do ano. */
    static int[] aquaDaily(int year) throws IOException {
        return aquaDaily(year, region());
    }

    /** Focos do satélite de referência (AQUA_M-T) na caixa em cada dia de agosto a outubro do ano. */
    static int[] aquaDaily(int year, Box box) throws IOException {
        Predicate<FireDetection> inSeason = f -> box.contains(f.latitude(), f.longitude())
                && f.timeUtc().getMonthValue() >= 8 && f.timeUtc().getMonthValue() <= 10;
        List<FireDetection> detections = new ArrayList<>();
        if (year <= LAST_REFERENCE_YEAR) {
            detections.addAll(InpeFocos.read(InpeFocos.referenceBrazil(year), inSeason));
        } else {
            for (int month = 8; month <= 10; month++) {
                detections.addAll(InpeFocos.read(InpeFocos.monthlyBrazil(YearMonth.of(year, month)),
                        inSeason.and(f -> f.satellite().equals("AQUA_M-T"))));
            }
        }
        LocalDate first = LocalDate.of(year, 8, 1);
        int[] counts = new int[SEASON_DAYS];
        for (FireDetection f : detections) {
            counts[(int) ChronoUnit.DAYS.between(first, f.timeUtc().toLocalDate())]++;
        }
        return counts;
    }

    /** Cinco pontos do ERA5 que representam a região: o centro e os centros dos quatro quadrantes. */
    static double[][] era5Points() {
        Box box = region();
        double latC = (box.south() + box.north()) / 2;
        double lonC = (box.west() + box.east()) / 2;
        double dLat = (box.north() - box.south()) / 4;
        double dLon = (box.east() - box.west()) / 4;
        return new double[][] {{latC, lonC}, {latC - dLat, lonC - dLon}, {latC - dLat, lonC + dLon},
                {latC + dLat, lonC - dLon}, {latC + dLat, lonC + dLon}};
    }

    /** Lê a perda de floresta (uma peça de ~120 MB) e os focos de cada estação, inclusive o arquivo anual de 2022. */
    static RegionalCounts load() throws IOException {
        GeoGrid careiro = new GeoGrid(RealScenario.CAREIRO_LATITUDE, RealScenario.CAREIRO_LONGITUDE, 512, 512, 30f);
        double blockLat = careiro.north() - careiro.south();
        double blockLon = careiro.east() - careiro.west();
        Box box = region();
        double south = box.south();
        double north = box.north();
        double west = box.west();
        double east = box.east();
        String tile = HansenLoss.tileName(careiro.centerLatitude(), careiro.centerLongitude());
        if (!tile.equals(HansenLoss.tileName(south, west)) || !tile.equals(HansenLoss.tileName(north, east))) {
            throw new IllegalStateException("a região passa da peça " + tile);
        }
        int blocks = ROWS * COLUMNS;

        LandCoverRaster raster = LandCoverRaster.read(HansenLoss.tile(tile), south, north, west, east);
        double[][] loss = new double[blocks][];
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLUMNS; c++) {
                double s = south + r * blockLat;
                double w = west + c * blockLon;
                loss[r * COLUMNS + c] = HansenLoss.hectaresByYear(raster, s, s + blockLat, w, w + blockLon);
            }
        }

        Predicate<FireDetection> region = f -> box.contains(f.latitude(), f.longitude());
        double[][][] focos = new double[LAST_SEASON - FIRST_SEASON + 1][4][blocks];
        for (int year = FIRST_SEASON; year <= LAST_SEASON; year++) {
            for (FireDetection f : season(year, region.and(InpeFocos.viirsNppNoaa20()))) {
                int r = (int) Math.floor((f.latitude() - south) / blockLat);
                int c = (int) Math.floor((f.longitude() - west) / blockLon);
                focos[year - FIRST_SEASON][f.timeUtc().getMonthValue() - 8][r * COLUMNS + c]++;
            }
        }
        String description = String.format(Locale.ROOT, "%d blocos de %.0f m (%d x %d), de %.3f a %.3f de latitude e"
                + " %.3f a %.3f de longitude; peca %s do Global Forest Change %s", blocks,
                careiro.width() * careiro.cellSizeMeters(), COLUMNS, ROWS, south, north, west, east, tile,
                HansenLoss.VERSION);
        return new RegionalCounts(description, focos, loss);
    }

    /** Focos de agosto a novembro do ano; até 2022 não há arquivo mensal, e eles saem do arquivo anual. */
    private static List<FireDetection> season(int year, Predicate<FireDetection> filter) throws IOException {
        Predicate<FireDetection> augustToNovember = f -> f.timeUtc().getMonthValue() >= 8
                && f.timeUtc().getMonthValue() <= 11;
        if (year < 2023) {
            return InpeFocos.read(InpeFocos.annualBrazil(year), filter.and(augustToNovember));
        }
        List<FireDetection> detections = new ArrayList<>();
        for (YearMonth m : FocusHistory.season(year)) {
            detections.addAll(InpeFocos.read(InpeFocos.monthlyBrazil(m), filter.and(augustToNovember)));
        }
        return detections;
    }

    int blocks() {
        return ROWS * COLUMNS;
    }

    /** Focos do bloco na estação, de agosto a novembro. */
    double focos(int season, int block) {
        double total = 0;
        for (double[] month : focos[season - FIRST_SEASON]) {
            total += month[block];
        }
        return total;
    }

    double lossHectares(int block, int year) {
        return loss[block][year - 2000];
    }

    /** Fração dos focos das estações que caiu no mês (8 a 11), somando todos os blocos. */
    double monthShare(List<Integer> seasons, int month) {
        double inMonth = 0;
        double total = 0;
        for (int season : seasons) {
            for (int m = 0; m < 4; m++) {
                for (double count : focos[season - FIRST_SEASON][m]) {
                    total += count;
                    inMonth += m == month - 8 ? count : 0;
                }
            }
        }
        return inMonth / total;
    }

    /**
     * Variáveis escolhidas do bloco na estação, em log(1 + x): [0] focos da estação anterior, [1] perda de floresta
     * no ano anterior (ha), [2] perda acumulada de 2001 ao ano anterior (ha).
     */
    double[] features(int season, int block, int[] chosen) {
        double accumulated = 0;
        for (int year = 2001; year <= season - 1; year++) {
            accumulated += lossHectares(block, year);
        }
        double[] all = {Math.log1p(focos(season - 1, block)), Math.log1p(lossHectares(block, season - 1)),
                Math.log1p(accumulated)};
        double[] result = new double[chosen.length];
        for (int k = 0; k < chosen.length; k++) {
            result[k] = all[chosen[k]];
        }
        return result;
    }

    /** Regressão de Poisson dos focos de cada bloco nas variáveis escolhidas, com todos os blocos das estações. */
    PoissonRegression fit(List<Integer> seasons, int[] chosen) {
        List<double[]> x = new ArrayList<>();
        List<Double> y = new ArrayList<>();
        for (int season : seasons) {
            for (int b = 0; b < blocks(); b++) {
                x.add(features(season, b, chosen));
                y.add(focos(season, b));
            }
        }
        return PoissonRegression.fit(x.toArray(new double[0][]), y.stream().mapToDouble(Double::doubleValue).toArray());
    }
}
