package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InpeFocosTest {

    // mesmo formato do focos_mensal_br_AAAAMM.csv, inclusive o espaço antes dos números
    private static final String CSV = """
            id,lat,lon,data_hora_gmt,satelite,municipio,estado,pais,municipio_id,estado_id,pais_id,numero_dias_sem_chuva,precipitacao,risco_fogo,bioma,frp
            a1, -3.390000, -59.850000,2023-10-03 17:42:00,NOAA-20,CAREIRO,AMAZONAS,Brasil,1301001,13,33,7,0.0,0.62,Amazônia,12.4
            a2, -3.380000, -59.840000,2023-10-03 05:10:00,NPP-375,CAREIRO,AMAZONAS,Brasil,1301001,13,33,6,0.0,0.55,Amazônia,
            a3, -3.385000, -59.845000,2023-10-04 17:30:00,AQUA_M-T,CAREIRO,AMAZONAS,Brasil,1301001,13,33,8,0.0,0.70,Amazônia,30.1
            a4, -11.310000, -43.860000,2023-10-01 00:04:21,MSG-03,MANSIDÃO,BAHIA,Brasil,2920452,29,33,3,0.0,1.0,Cerrado,
            """;

    @TempDir
    Path pasta;

    private Path gravar() throws IOException {
        Path arquivo = pasta.resolve("focos.csv");
        Files.writeString(arquivo, CSV, StandardCharsets.UTF_8);
        return arquivo;
    }

    @Test
    void arquivoDoMesCorrenteVenceComAIdade() throws IOException {
        Path arquivo = gravar();
        java.nio.file.Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.from(
                java.time.Instant.now().minus(java.time.Duration.ofHours(7))));

        assertThat(InpeFocos.isOlderThan(arquivo, java.time.Duration.ofHours(6))).isTrue();
        assertThat(InpeFocos.isOlderThan(arquivo, java.time.Duration.ofHours(8))).isFalse();
    }

    @Test
    void leTodasAsLinhasComCoordenadaHorarioESatelite() throws IOException {
        List<FireDetection> focos = InpeFocos.read(gravar(), f -> true);

        assertThat(focos).hasSize(4);
        FireDetection primeiro = focos.get(0);
        assertThat(primeiro.latitude()).isEqualTo(-3.39);
        assertThat(primeiro.longitude()).isEqualTo(-59.85);
        assertThat(primeiro.timeUtc()).isEqualTo(LocalDateTime.of(2023, 10, 3, 17, 42));
        assertThat(primeiro.satellite()).isEqualTo("NOAA-20");
        assertThat(primeiro.municipality()).isEqualTo("CAREIRO");
        assertThat(primeiro.frp()).isEqualTo(12.4f);
        assertThat(focos.get(1).frp()).as("FRP vazio").isNull();
        assertThat(focos.get(3).municipality()).isEqualTo("MANSIDÃO");
    }

    @Test
    void leDiasSemChuvaERiscoDeFogoEMarcaOValorAusenteDoInpeComoNulo() throws IOException {
        Path arquivo = pasta.resolve("risco.csv");
        Files.writeString(arquivo, """
                id,lat,lon,data_hora_gmt,satelite,municipio,numero_dias_sem_chuva,precipitacao,risco_fogo,frp
                b1, -3.39, -59.85,2026-09-07 17:42:00,NOAA-20,CAREIRO DA VARZEA,12,0.0,0.87,40.5
                b2, -3.38, -59.84,2026-09-07 05:10:00,NPP-375,CAREIRO DA VARZEA,-999,0.0,-999,
                b3, -3.37, -59.83,2026-09-07 05:12:00,NPP-375,CAREIRO DA VARZEA,,0.0,,
                """, StandardCharsets.UTF_8);

        List<FireDetection> focos = InpeFocos.read(arquivo, f -> true);

        assertThat(focos.get(0).daysWithoutRain()).isEqualTo(12f);
        assertThat(focos.get(0).fireRisk()).isEqualTo(0.87f);
        assertThat(focos.get(1).daysWithoutRain()).as("-999 do INPE").isNull();
        assertThat(focos.get(1).fireRisk()).isNull();
        assertThat(focos.get(2).daysWithoutRain()).as("vazio").isNull();
        assertThat(focos.get(2).fireRisk()).isNull();
        // o CSV mensal completo traz as duas colunas
        assertThat(InpeFocos.read(gravar(), f -> true).get(0).fireRisk()).isEqualTo(0.62f);
        // sem as colunas (arquivos anual e de referência), nulo
        Path semColunas = pasta.resolve("sem-colunas.csv");
        Files.writeString(semColunas, """
                id,lat,lon,data_hora_gmt,satelite
                c1, -3.39, -59.85,2026-09-07 17:42:00,NOAA-20
                """, StandardCharsets.UTF_8);
        assertThat(InpeFocos.read(semColunas, f -> true).get(0).daysWithoutRain()).isNull();
    }

    @Test
    void filtraPelaGradeEPelosSatelitesViirs() throws IOException {
        var grade = new GeoGrid(-3.387, -59.848, 512, 512, 30f);

        List<FireDetection> focos = InpeFocos.read(gravar(), InpeFocos.inside(grade).and(InpeFocos.viirs()));

        assertThat(focos).extracting(FireDetection::satellite).containsExactly("NOAA-20", "NPP-375");
    }

    @Test
    void leituraComAGradeDaOMesmoResultadoQueOFiltroDeDentro() throws IOException {
        var grade = new GeoGrid(-3.387, -59.848, 512, 512, 30f);

        List<FireDetection> comGrade = InpeFocos.read(gravar(), grade, InpeFocos.viirs());

        assertThat(comGrade).isEqualTo(InpeFocos.read(gravar(), InpeFocos.inside(grade).and(InpeFocos.viirs())));
        assertThat(comGrade).hasSize(2);
        // grade longe de todos os focos: nada
        assertThat(InpeFocos.read(gravar(), new GeoGrid(-20.0, -45.0, 10, 10, 30f), f -> true)).isEmpty();
    }

    @Test
    void viirsSemONoaa21ContaIgualEmTodosOsAnos() throws IOException {
        Path arquivo = pasta.resolve("constelacao.csv");
        Files.writeString(arquivo, """
                id,lat,lon,data_hora_gmt,satelite
                b1, -3.39, -59.85,2026-09-03 17:42:00,NOAA-20
                b2, -3.39, -59.85,2026-09-03 18:30:00,NOAA-21
                b3, -3.39, -59.85,2026-09-03 05:10:00,NPP-375D
                b4, -3.39, -59.85,2026-09-03 16:00:00,AQUA_M-T
                """, StandardCharsets.UTF_8);

        List<FireDetection> focos = InpeFocos.read(arquivo, InpeFocos.viirsNppNoaa20());

        assertThat(focos).extracting(FireDetection::satellite).containsExactly("NOAA-20", "NPP-375D");
    }

    @Test
    void leOArquivoAnualQueUsaOutrosNomesDeColuna() throws IOException {
        // formato do focos_br_todos-sats_AAAA.csv (2022 e antes): latitude, longitude, data_pas e espaços em volta
        Path arquivo = pasta.resolve("anual.csv");
        Files.writeString(arquivo, """
                latitude,longitude,data_pas,satelite,pais,estado,municipio,bioma,numero_dias_sem_chuva,precipitacao,risco_fogo,id_area_industrial,frp
                  -3.390000 ,  -59.850000 ,2022-09-14 17:20:00,NOAA-20,Brasil,AMAZONAS,CAREIRO,Amazônia, 14 ,0.0,0.9, 0 ,8.5
                """, StandardCharsets.UTF_8);

        List<FireDetection> focos = InpeFocos.read(arquivo, f -> true);

        assertThat(focos).hasSize(1);
        assertThat(focos.get(0).latitude()).isEqualTo(-3.39);
        assertThat(focos.get(0).longitude()).isEqualTo(-59.85);
        assertThat(focos.get(0).timeUtc()).isEqualTo(LocalDateTime.of(2022, 9, 14, 17, 20));
        assertThat(focos.get(0).satellite()).isEqualTo("NOAA-20");
        assertThat(focos.get(0).municipality()).isEqualTo("CAREIRO");
        assertThat(focos.get(0).frp()).isEqualTo(8.5f);
    }

    @Test
    void arquivoDoSateliteDeReferenciaNaoTemColunaDeSatelite() throws IOException {
        // formato do focos_br_ref_AAAA.csv: só o satélite de referência (o AQUA_M-T desde 2003)
        Path arquivo = pasta.resolve("referencia.csv");
        Files.writeString(arquivo, """
                id_bdq,foco_id,lat,lon,data_pas,pais,estado,municipio,bioma
                 9988885 ,5e864494,  -3.390000 ,  -59.850000 ,2015-09-20 17:05:00,Brasil,AMAZONAS,CAREIRO,Amazônia
                """, StandardCharsets.UTF_8);

        List<FireDetection> focos = InpeFocos.read(arquivo, f -> true);

        assertThat(focos).hasSize(1);
        assertThat(focos.get(0).satellite()).isEqualTo(InpeFocos.REFERENCE);
        assertThat(focos.get(0).timeUtc()).isEqualTo(LocalDateTime.of(2015, 9, 20, 17, 5));
        assertThat(focos.get(0).frp()).isNull();
    }

    @Test
    void leOCsvDeDentroDoZipSemExtrairParaODisco() throws IOException {
        Path zip = pasta.resolve("focos.zip");
        try (var saida = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip))) {
            saida.putNextEntry(new java.util.zip.ZipEntry("leia-me.txt"));
            saida.write("nao e o CSV".getBytes(StandardCharsets.UTF_8));
            saida.closeEntry();
            saida.putNextEntry(new java.util.zip.ZipEntry("focos.csv"));
            saida.write(CSV.getBytes(StandardCharsets.UTF_8));
            saida.closeEntry();
        }

        List<FireDetection> focos = InpeFocos.read(zip, InpeFocos.viirs());

        assertThat(focos).extracting(FireDetection::satellite).containsExactly("NOAA-20", "NPP-375");
        assertThat(pasta.toFile().list()).containsExactly("focos.zip");
    }

    @Test
    void enderecoDoArquivoDeReferencia() {
        assertThat(InpeFocos.referenceUrl(2025)).isEqualTo("https://dataserver-coids.inpe.br/queimadas/queimadas/"
                + "focos/csv/anual/Brasil_sat_ref/focos_br_ref_2025.zip");
    }

    @Test
    void enderecoDoArquivoAnual() {
        assertThat(InpeFocos.annualUrl(2022)).isEqualTo("https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/"
                + "anual/Brasil_todos_sats/focos_br_todos-sats_2022.zip");
    }

    @Test
    void enderecoDoArquivoMensal() {
        assertThat(InpeFocos.monthlyUrl(java.time.YearMonth.of(2023, 10))).isEqualTo(
                "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/Brasil/focos_mensal_br_202310.zip");
    }

    @Test
    void enderecoDoArquivoMensalDaAmericaDoSul() {
        // 2023 em ZIP; de 2024 em diante, em CSV direto; antes de 2023, o INPE não publica
        assertThat(InpeFocos.southAmericaUrl(java.time.YearMonth.of(2023, 9))).isEqualTo(
                "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/America_Sul/focos_mensal_202309.zip");
        assertThat(InpeFocos.southAmericaCsvUrl(java.time.YearMonth.of(2026, 11))).isEqualTo(
                "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/mensal/America_Sul/focos_mensal_202611.csv");
    }

    @Test
    void arquivoDeMesPassadoBaixadoComOMesAbertoVence() throws IOException {
        Path arquivo = gravar();
        java.time.YearMonth novembro = java.time.YearMonth.of(2026, 11);
        java.time.Instant dezembro = java.time.Instant.parse("2026-12-03T10:00:00Z");
        java.time.Instant agora = java.time.Instant.parse("2026-11-27T10:00:00Z");

        // baixado em 27/11: em dezembro, novembro está fechado e o arquivo ficou pela metade
        java.nio.file.Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.from(agora));
        assertThat(InpeFocos.stale(arquivo, novembro, dezembro)).isTrue();
        // baixado em 2/12, depois do fim do mês: vale
        java.nio.file.Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.from(
                java.time.Instant.parse("2026-12-02T00:00:00Z")));
        assertThat(InpeFocos.stale(arquivo, novembro, dezembro)).isFalse();
        // o mês corrente vale por 6 horas
        java.nio.file.Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.from(
                agora.minus(java.time.Duration.ofHours(7))));
        assertThat(InpeFocos.stale(arquivo, novembro, agora)).isTrue();
        java.nio.file.Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.from(
                agora.minus(java.time.Duration.ofHours(1))));
        assertThat(InpeFocos.stale(arquivo, novembro, agora)).isFalse();
    }

    @Test
    void recorteGuardaSoAsLinhasDaCaixaComOCabecalho() throws IOException {
        Path arquivo = gravar();
        GeoGrid caixa = new GeoGrid(-3.385, -59.845, 10, 10, 300f);
        Path recorte = pasta.resolve("recorte").resolve("focos-caixa.csv");

        InpeFocos.subset(arquivo, caixa, recorte);

        List<String> linhas = Files.readAllLines(recorte, StandardCharsets.UTF_8);
        assertThat(linhas).hasSize(4);
        assertThat(linhas.get(0)).startsWith("id,lat,lon");
        assertThat(InpeFocos.read(recorte, caixa, f -> true)).isEqualTo(InpeFocos.read(arquivo, caixa, f -> true));
        assertThat(InpeFocos.read(recorte, f -> true)).extracting(FireDetection::municipality)
                .doesNotContain("MANSIDÃO");
    }

    @Test
    void leOPaisDoFoco() throws IOException {
        // o arquivo da América do Sul tem as mesmas colunas; o país distingue os focos de fora do Brasil
        Path arquivo = pasta.resolve("america-do-sul.csv");
        Files.writeString(arquivo, """
                id,lat,lon,data_hora_gmt,satelite,municipio,estado,pais,municipio_id,estado_id,pais_id,numero_dias_sem_chuva,precipitacao,risco_fogo,bioma,frp
                b1,  3.120000, -59.800000,2026-11-24 17:20:00,NOAA-21,Upper Takutu-Upper Essequibo,Upper Takutu,Guyana,1,2,3,4,0.0,1.0,,8.1
                b2, -3.390000, -59.850000,2026-11-24 05:10:00,NPP-375,CAREIRO,AMAZONAS,Brasil,1301001,13,33,6,0.0,0.55,Amazônia,
                """, StandardCharsets.UTF_8);
        Path semPais = pasta.resolve("sem-pais.csv");
        Files.writeString(semPais, """
                latitude,longitude,data_pas,satelite,municipio
                -3.39,-59.85,2022-10-03 17:42:00,NOAA-20,CAREIRO
                """, StandardCharsets.UTF_8);

        List<FireDetection> focos = InpeFocos.read(arquivo, f -> true);

        assertThat(focos).extracting(FireDetection::country).containsExactly("Guyana", "Brasil");
        assertThat(focos.get(0).outsideBrazil()).isTrue();
        assertThat(focos.get(1).outsideBrazil()).isFalse();
        assertThat(focos.get(0).country()).as("um texto só por país, não um por linha").isSameAs("Guyana");
        assertThat(InpeFocos.read(semPais, f -> true).get(0).country()).as("sem a coluna, o Brasil").isEqualTo("Brasil");
        assertThat(InpeFocos.read(semPais, f -> true).get(0).outsideBrazil()).isFalse();
    }

    // o cache binário da fase 33: nos testes o cache fica desligado, e estes passam a própria pasta

    private static final GeoGrid CAREIRO = new GeoGrid(-3.387, -59.848, 512, 512, 30f);
    private static final GeoGrid MIL_KM = new GeoGrid(0, -59.8, 100, 100, 10_000f);

    private Path cache() {
        return pasta.resolve("cache");
    }

    @Test
    void osFocosPeloCacheSaoIguaisAosDoCsvUmAUmENaMesmaOrdem() throws IOException {
        Path arquivo = gravar();
        List<FireDetection> doCsv = InpeFocos.read(arquivo, CAREIRO, f -> true);

        List<FireDetection> montandoOCache = InpeFocos.read(arquivo, CAREIRO, f -> true, cache());
        List<FireDetection> doCache = InpeFocos.read(arquivo, CAREIRO, f -> true, cache());

        assertThat(doCsv).hasSize(3);
        assertThat(montandoOCache).containsExactlyElementsOf(doCsv);
        assertThat(doCache).containsExactlyElementsOf(doCsv);
        assertThat(InpeFocos.read(arquivo, CAREIRO, InpeFocos.viirs(), cache()))
                .containsExactlyElementsOf(InpeFocos.read(arquivo, CAREIRO, InpeFocos.viirs()));
        // pelo cache, as próprias colunas (fase 36), sem montar a lista de objetos
        assertThat(doCache).isInstanceOf(DetectionColumns.class);
    }

    @Test
    void comOCacheProntoOCsvSoELidoDeNovoQuandoMudaATamanhoOuAData() throws IOException {
        Path arquivo = gravar();
        java.nio.file.attribute.FileTime data = Files.getLastModifiedTime(arquivo);
        InpeFocos.read(arquivo, CAREIRO, f -> true, cache());

        // o mesmo tamanho e a mesma data, com outro conteúdo: a leitura vem do cache
        Files.writeString(arquivo, CSV.replace("12.4", "99.9"), StandardCharsets.UTF_8);
        Files.setLastModifiedTime(arquivo, data);
        assertThat(InpeFocos.read(arquivo, CAREIRO, f -> true, cache()).get(0).frp()).isEqualTo(12.4f);

        Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.fromMillis(data.toMillis() + 1000));
        assertThat(InpeFocos.read(arquivo, CAREIRO, f -> true, cache()).get(0).frp()).isEqualTo(99.9f);
    }

    @Test
    void oCacheGuardaOsCamposAusentesOSateliteDeReferenciaEOPais() throws IOException {
        Path risco = pasta.resolve("risco.csv");
        Files.writeString(risco, """
                id,lat,lon,data_hora_gmt,satelite,municipio,numero_dias_sem_chuva,precipitacao,risco_fogo,frp
                b1, -3.39, -59.85,2026-09-07 17:42:00,NOAA-20,CAREIRO DA VARZEA,12,0.0,0.87,40.5
                b2, -3.38, -59.84,2026-09-07 05:10:00,NPP-375,CAREIRO DA VARZEA,-999,0.0,-999,
                b3, -3.37, -59.83,2026-09-07 05:12:00,NPP-375,CAREIRO DA VARZEA,,0.0,,
                """, StandardCharsets.UTF_8);
        Path referencia = pasta.resolve("referencia.csv");
        Files.writeString(referencia, """
                id_bdq,foco_id,lat,lon,data_pas,pais,estado,municipio,bioma
                 9988885 ,5e864494,  -3.390000 ,  -59.850000 ,2015-09-20 17:05:00,Brasil,AMAZONAS,CAREIRO,Amazônia
                """, StandardCharsets.UTF_8);
        Path americaDoSul = pasta.resolve("america-do-sul.csv");
        Files.writeString(americaDoSul, """
                id,lat,lon,data_hora_gmt,satelite,municipio,estado,pais,municipio_id,estado_id,pais_id,numero_dias_sem_chuva,precipitacao,risco_fogo,bioma,frp
                b1,  3.120000, -59.800000,2026-11-24 17:20:00,NOAA-21,Upper Takutu-Upper Essequibo,Upper Takutu,Guyana,1,2,3,4,0.0,1.0,,8.1
                b2, -3.390000, -59.850000,2026-11-24 05:10:00,NPP-375,CAREIRO,AMAZONAS,Brasil,1301001,13,33,6,0.0,0.55,Amazônia,
                """, StandardCharsets.UTF_8);

        for (Path arquivo : List.of(risco, referencia)) {
            InpeFocos.read(arquivo, CAREIRO, f -> true, cache());
            assertThat(InpeFocos.read(arquivo, CAREIRO, f -> true, cache())).as(arquivo.getFileName().toString())
                    .containsExactlyElementsOf(InpeFocos.read(arquivo, CAREIRO, f -> true));
        }
        InpeFocos.read(americaDoSul, MIL_KM, f -> true, cache());
        List<FireDetection> paises = InpeFocos.read(americaDoSul, MIL_KM, f -> true, cache());

        assertThat(paises).containsExactlyElementsOf(InpeFocos.read(americaDoSul, MIL_KM, f -> true));
        assertThat(paises.get(0).country()).as("um texto só por país").isSameAs("Guyana");
        assertThat(InpeFocos.read(referencia, CAREIRO, f -> true, cache()).get(0).satellite())
                .isEqualTo(InpeFocos.REFERENCE);
    }

    @Test
    void oZipPeloCacheEIgualAoZip() throws IOException {
        Path zip = pasta.resolve("focos.zip");
        try (var saida = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip))) {
            saida.putNextEntry(new java.util.zip.ZipEntry("focos.csv"));
            saida.write(CSV.getBytes(StandardCharsets.UTF_8));
            saida.closeEntry();
        }

        InpeFocos.read(zip, CAREIRO, f -> true, cache());

        assertThat(InpeFocos.read(zip, CAREIRO, f -> true, cache()))
                .containsExactlyElementsOf(InpeFocos.read(zip, CAREIRO, f -> true));
    }

    @Test
    void cadaCaixaTemOSeuCache() throws IOException {
        Path arquivo = gravar();
        GeoGrid bahia = new GeoGrid(-11.31, -43.86, 10, 10, 1000f);

        InpeFocos.read(arquivo, CAREIRO, f -> true, cache());
        InpeFocos.read(arquivo, bahia, f -> true, cache());

        assertThat(InpeFocos.read(arquivo, CAREIRO, f -> true, cache())).hasSize(3);
        assertThat(InpeFocos.read(arquivo, bahia, f -> true, cache())).extracting(FireDetection::municipality)
                .containsExactly("MANSIDÃO");
        try (var arquivos = Files.list(cache())) {
            assertThat(arquivos).hasSize(2);
        }
    }

    /** As colunas de dois focos no formato do cache, com o país e o FRP escolhidos. */
    private static BinaryCache.Sections colunas(int[] pais, float[] frp) {
        return new BinaryCache.Sections()
                .put("latitude", new double[] {-3.4, -3.5})
                .put("longitude", new double[] {-60.0, -60.1})
                .put("segundos", new long[] {0, 3600})
                .put("satelite", new int[] {0, 0})
                .put("municipio", new int[] {1, 1})
                .put("pais", pais)
                .put("frp", frp)
                .put("dias_sem_chuva", new float[] {1, 2})
                .put("risco_fogo", new float[] {0.5f, 0.6f})
                .put("textos", new String[] {"AQUA_M-T", "CAREIRO", "Brasil"});
    }

    @Test
    void colunasDoCacheQueNaoBatemNaoServem() {
        assertThat(InpeFocos.Columns.detections(colunas(new int[] {2, 2}, new float[] {10, 20}), f -> true))
                .as("colunas inteiras").hasSize(2);
        assertThat(InpeFocos.Columns.detections(colunas(new int[] {2, 7}, new float[] {10, 20}), f -> true))
                .as("país fora dos textos").isNull();
        assertThat(InpeFocos.Columns.detections(colunas(new int[] {2, -1}, new float[] {10, 20}), f -> true))
                .as("índice negativo").isNull();
        assertThat(InpeFocos.Columns.detections(colunas(new int[] {2, 2}, new float[] {10}), f -> true))
                .as("coluna mais curta").isNull();
        assertThat(InpeFocos.Columns.detections(new BinaryCache.Sections().put("latitude", new double[] {-3.4}),
                f -> true)).as("colunas que faltam").isNull();
    }
}
