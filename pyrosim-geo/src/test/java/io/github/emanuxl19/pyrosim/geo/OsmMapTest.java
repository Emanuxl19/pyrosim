package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OsmMapTest {

    // grade de 40 x 20 células de 30 m
    private final GeoGrid grade = new GeoGrid(-3.1, -60.0, 40, 20, 30f);

    @TempDir
    Path pasta;

    private String nd(double x, double y) {
        return String.format(Locale.ROOT, "<nd ref=\"1\" lat=\"%.7f\" lon=\"%.7f\"/>", grade.latitudeOf(y),
                grade.longitudeOf(x));
    }

    /** Formato do Overpass com {@code out geom}: cada via traz a geometria nos {@code nd}. */
    private Path xml() throws IOException {
        String texto = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<osm version=\"0.6\">\n"
                + "<node id=\"10\" lat=\"" + grade.latitudeOf(15) + "\" lon=\"" + grade.longitudeOf(30) + "\">"
                + "<tag k=\"place\" v=\"village\"/><tag k=\"name\" v=\"Vila São João\"/></node>\n"
                + "<node id=\"11\" lat=\"-3.1\" lon=\"-60.0\"/>\n"
                // nó com nome mas sem place (uma escola): não é lugar
                + "<node id=\"12\" lat=\"-3.1\" lon=\"-60.0\"><tag k=\"amenity\" v=\"school\"/>"
                + "<tag k=\"name\" v=\"Escola Estadual\"/></node>\n"
                + "<way id=\"1\"><bounds minlat=\"0\" minlon=\"0\" maxlat=\"0\" maxlon=\"0\"/>" + nd(0, 5) + nd(39, 5)
                + "<tag k=\"highway\" v=\"primary\"/></way>\n"
                + "<way id=\"2\">" + nd(10, 0) + nd(10, 19) + "<tag k=\"highway\" v=\"residential\"/></way>\n"
                + "<way id=\"3\">" + nd(20, 10) + nd(26, 10) + nd(26, 14) + nd(20, 14) + nd(20, 10)
                + "<tag k=\"landuse\" v=\"industrial\"/></way>\n"
                + "<way id=\"4\">" + nd(0, 18) + nd(5, 18) + "<tag k=\"highway\" v=\"footway\"/></way>\n"
                + "</osm>\n";
        Path arquivo = pasta.resolve("osm.xml");
        Files.writeString(arquivo, texto, StandardCharsets.UTF_8);
        return arquivo;
    }

    @Test
    void leViasELugaresDoXmlDoOverpass() throws IOException {
        List<OsmXml.Way> vias = new ArrayList<>();
        List<OsmXml.Place> lugares = new ArrayList<>();

        OsmXml.read(xml(), new OsmXml.Handler() {
            @Override
            public void way(OsmXml.Way way) {
                vias.add(way);
            }

            @Override
            public void place(OsmXml.Place place) {
                lugares.add(place);
            }
        });

        assertThat(vias).hasSize(4);
        assertThat(vias.get(0).tags()).containsEntry("highway", "primary");
        assertThat(vias.get(0).latitudes()).hasSize(2);
        assertThat(vias.get(2).closed()).isTrue();
        // o nó sem tags não vira lugar; o com place e name vira
        assertThat(lugares).singleElement().satisfies(p -> {
            assertThat(p.name()).isEqualTo("Vila São João");
            assertThat(p.kind()).isEqualTo("village");
        });
    }

    @Test
    void cadaFeicaoViraUmCodigoNaGrade() throws IOException {
        byte[] mapa = OsmMap.rasterize(xml(), grade, false);

        assertThat(mapa[5 * 40 + 20]).as("via principal").isEqualTo(OsmMap.MAJOR_ROAD);
        assertThat(mapa[15 * 40 + 10]).as("rua").isEqualTo(OsmMap.ROAD);
        assertThat(mapa[5 * 40 + 10]).as("cruzamento: fica a principal").isEqualTo(OsmMap.MAJOR_ROAD);
        assertThat(mapa[12 * 40 + 23]).as("zona industrial").isEqualTo(OsmMap.ZONE);
        assertThat(mapa[18 * 40 + 2]).as("calçada não entra").isZero();
        assertThat(mapa[17 * 40 + 35]).as("fora de tudo").isZero();
    }

    @Test
    void noMapaRegionalSoAsViasPrincipaisEntram() throws IOException {
        byte[] mapa = OsmMap.rasterize(xml(), grade, true);

        assertThat(mapa[5 * 40 + 20]).isEqualTo(OsmMap.MAJOR_ROAD);
        assertThat(mapa[15 * 40 + 10]).isZero();
        assertThat(mapa[12 * 40 + 23]).isZero();
    }

    @Test
    void respostaCortadaPeloTempoDoOverpassEhRecusada() throws IOException {
        Path cortado = pasta.resolve("cortado.xml");
        Files.writeString(cortado, "<osm><way id=\"1\"/><remark> runtime error: Query timed out in \"query\""
                + " at line 1 after 301 seconds. </remark></osm>", StandardCharsets.UTF_8);

        assertThat(OsmMap.endsWithRuntimeError(cortado)).isTrue();
        assertThat(OsmMap.endsWithRuntimeError(xml())).isFalse();
    }

    @Test
    void consultaDoOverpassPedeACaixaDaGrade() {
        String consulta = OsmMap.cityQuery(grade);

        assertThat(consulta).contains("out geom").contains("highway").contains("landuse")
                .contains(String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", grade.south(), grade.west(),
                        grade.north(), grade.east()));
    }

    @Test
    void gradeDentroDaCaixaDeOutraPodeUsarOArquivoDela() throws IOException {
        // quadro menor, de 10 x 7 células, no meio da grade de 40 x 20
        GeoGrid dentro = new GeoGrid(grade.latitudeOf(5), grade.longitudeOf(10), 10, 7, 30f);
        GeoGrid metadeFora = new GeoGrid(grade.latitudeOf(5), grade.longitudeOf(39), 10, 7, 30f);

        assertThat(OsmMap.contains(grade, dentro)).isTrue();
        assertThat(OsmMap.contains(grade, metadeFora)).isFalse();
        assertThat(OsmMap.contains(dentro, grade)).isFalse();

        // a via principal da linha 5 da grade grande passa no meio do quadro menor
        byte[] mapa = OsmMap.rasterize(xml(), dentro, false);
        assertThat(mapa[3 * 10 + 3]).isEqualTo(OsmMap.MAJOR_ROAD);
    }

    // o cache binário da fase 33: nos testes o cache fica desligado, e estes passam a própria pasta

    @Test
    void asRuasPeloCacheSaoIguaisAsDoXmlQueSoELidoDeNovoQuandoMuda() throws IOException {
        Path arquivo = xml();
        Path cache = pasta.resolve("cache");
        byte[] doXml = OsmMap.rasterize(arquivo, grade, false);
        java.nio.file.attribute.FileTime data = Files.getLastModifiedTime(arquivo);

        assertThat(OsmMap.rasterize(arquivo, grade, false, cache)).containsExactly(doXml);
        // o mesmo tamanho e a mesma data, com outro conteúdo: a leitura vem do cache
        Files.writeString(arquivo, Files.readString(arquivo).replace("primary", "footway"), StandardCharsets.UTF_8);
        Files.setLastModifiedTime(arquivo, data);
        assertThat(OsmMap.rasterize(arquivo, grade, false, cache)).containsExactly(doXml);

        Files.setLastModifiedTime(arquivo, java.nio.file.attribute.FileTime.fromMillis(data.toMillis() + 1000));
        byte[] mudou = OsmMap.rasterize(arquivo, grade, false, cache);
        assertThat(mudou).containsExactly(OsmMap.rasterize(arquivo, grade, false));
        assertThat(mudou).isNotEqualTo(doXml);
    }

    @Test
    void oMapaRegionalPeloCacheTemAsMesmasViasEOsMesmosLugares() throws IOException {
        Path arquivo = xml();
        Path cache = pasta.resolve("cache");
        OsmMap.Regional doXml = OsmMap.regional(arquivo, grade, null);

        OsmMap.regional(arquivo, grade, cache);
        OsmMap.Regional doCache = OsmMap.regional(arquivo, grade, cache);

        assertThat(doCache.roads()).containsExactly(doXml.roads());
        assertThat(doCache.places()).containsExactlyElementsOf(doXml.places());
        assertThat(doCache.places()).extracting(OsmXml.Place::name).containsExactly("Vila São João");
        assertThat(doCache.roads()).containsExactly(OsmMap.rasterize(arquivo, grade, true));
    }

    @Test
    void soAsViasPrincipaisEAsRuasTodasTemCachesSeparados() throws IOException {
        Path arquivo = xml();
        Path cache = pasta.resolve("cache");

        byte[] todas = OsmMap.rasterize(arquivo, grade, false, cache);
        byte[] principais = OsmMap.rasterize(arquivo, grade, true, cache);

        assertThat(todas).containsExactly(OsmMap.rasterize(arquivo, grade, false));
        assertThat(principais).containsExactly(OsmMap.rasterize(arquivo, grade, true));
        assertThat(OsmMap.rasterize(arquivo, grade, false, cache)).containsExactly(todas);
    }

    @Test
    void cacheRegionalQueNaoBateComAGradeOuEntreSiNaoServe() {
        GeoGrid dois = new GeoGrid(-3.2, -59.94, 2, 2, 1000f);
        BinaryCache.Sections inteiro = new BinaryCache.Sections()
                .put("vias", new byte[4])
                .put("nomes", new String[] {"Manaus", "Iranduba"})
                .put("tipos", new String[] {"city", "town"})
                .put("latitudes", new double[] {-3.1, -3.2})
                .put("longitudes", new double[] {-60.0, -60.2});
        BinaryCache.Sections semTipo = new BinaryCache.Sections()
                .put("vias", new byte[4])
                .put("nomes", new String[] {"Manaus", "Iranduba"})
                .put("tipos", new String[] {"city"})
                .put("latitudes", new double[] {-3.1, -3.2})
                .put("longitudes", new double[] {-60.0, -60.2});

        assertThat(OsmMap.regionalFromCache(inteiro, dois).places()).extracting(OsmXml.Place::kind)
                .containsExactly("city", "town");
        assertThat(OsmMap.regionalFromCache(semTipo, dois)).as("um tipo a menos").isNull();
        assertThat(OsmMap.regionalFromCache(new BinaryCache.Sections().put("vias", new byte[4])
                .put("nomes", new String[] {"Manaus"}), dois)).as("sem os tipos nem as posições").isNull();
        assertThat(OsmMap.regionalFromCache(inteiro, new GeoGrid(-3.2, -59.94, 3, 3, 1000f)))
                .as("vias de outra grade").isNull();
    }
}
