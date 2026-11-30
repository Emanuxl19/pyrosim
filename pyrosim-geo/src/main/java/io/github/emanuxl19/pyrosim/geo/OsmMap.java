package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Ruas, vias principais, pistas de pouso, zonas industriais e comerciais e aeroportos do OpenStreetMap (© colaboradores
 * do OpenStreetMap, licença ODbL), baixados uma vez pelo Overpass e desenhados na grade: um byte por célula, com o
 * código da feição de maior prioridade ({@link #MAJOR_ROAD} &gt; {@link #ROAD} &gt; {@link #AIRPORT} &gt; {@link #ZONE}).
 * As vias também servem de aceiro na simulação ({@link Firebreaks}).
 */
public final class OsmMap {

    public static final byte ZONE = 1;
    public static final byte AIRPORT = 2;
    public static final byte ROAD = 3;
    public static final byte MAJOR_ROAD = 4;

    /** O servidor principal do Overpass e um espelho público (o principal vive lotado: HTTP 502). */
    private static final List<String> OVERPASS = List.of("https://overpass-api.de/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter");
    private static final Set<String> MAJOR = Set.of("motorway", "trunk", "primary", "secondary", "motorway_link",
            "trunk_link", "primary_link", "secondary_link");
    private static final Set<String> MINOR = Set.of("tertiary", "tertiary_link", "residential", "unclassified",
            "living_street");
    private static final Set<String> ZONES = Set.of("industrial", "commercial", "retail");

    /** Lugares com nome e as vias principais do mapa regional. */
    public record Regional(byte[] roads, List<OsmXml.Place> places) {
    }

    private OsmMap() {
    }

    private static final String CACHE_KIND = "osm";
    private static final int CACHE_VERSION = 1;

    /** A cidade na grade: todas as ruas de carro, pistas, zonas e aeroportos. */
    public static byte[] city(GeoGrid grid) throws IOException {
        return rasterize(download(cityQuery(grid), "cidade", grid), grid, false, BinaryCache.dir(CACHE_KIND));
    }

    /**
     * A cidade numa grade dentro da caixa de outra, lendo o arquivo da caixa maior (o quadro de Careiro dentro do de
     * Manaus): não baixa de novo o que já está no cache.
     */
    public static byte[] city(GeoGrid grid, GeoGrid source) throws IOException {
        if (!contains(source, grid)) {
            throw new IllegalArgumentException("a grade não cabe na caixa de onde as ruas seriam lidas");
        }
        return rasterize(download(cityQuery(source), "cidade", source), grid, false, BinaryCache.dir(CACHE_KIND));
    }

    /** Se a caixa de {@code inner} cabe inteira na de {@code outer}. */
    static boolean contains(GeoGrid outer, GeoGrid inner) {
        return inner.south() >= outer.south() && inner.north() <= outer.north() && inner.west() >= outer.west()
                && inner.east() <= outer.east();
    }

    /** O mapa regional: as vias principais desenhadas e as cidades, vilas e povoados com nome. */
    public static Regional regional(GeoGrid grid) throws IOException {
        return regional(download(regionalQuery(grid), "regiao", grid), grid, BinaryCache.dir(CACHE_KIND));
    }

    /**
     * O mapa regional do arquivo, pelo cache binário em {@code cacheDir} (fase 33): enquanto o XML tiver o mesmo tamanho
     * e a mesma data, as vias e os lugares saem prontos. Sem pasta, lê o XML.
     */
    static Regional regional(Path xml, GeoGrid grid, Path cacheDir) throws IOException {
        if (cacheDir == null) {
            return readRegional(xml, grid);
        }
        Path file = cacheDir.resolve(cacheName(xml, grid, "regional"));
        String key = cacheKey(xml, grid, "regional");
        return PathLocks.withLock(file, () -> {
            BinaryCache.Sections cached = BinaryCache.read(file, CACHE_KIND, key);
            Regional fromCache = cached == null ? null : regionalFromCache(cached, grid);
            if (fromCache != null) {
                return fromCache;
            }
            Regional regional = readRegional(xml, grid);
            List<OsmXml.Place> places = regional.places();
            store(file, key, new BinaryCache.Sections()
                    .put("vias", regional.roads())
                    .put("nomes", places.stream().map(OsmXml.Place::name).toArray(String[]::new))
                    .put("tipos", places.stream().map(OsmXml.Place::kind).toArray(String[]::new))
                    .put("latitudes", places.stream().mapToDouble(OsmXml.Place::latitude).toArray())
                    .put("longitudes", places.stream().mapToDouble(OsmXml.Place::longitude).toArray()));
            return regional;
        });
    }

    /**
     * {@link #rasterize(Path, GeoGrid, boolean)} pelo cache binário em {@code cacheDir}: enquanto o XML tiver o mesmo
     * tamanho e a mesma data, a grade sai pronta. Sem pasta, desenha.
     */
    static byte[] rasterize(Path xml, GeoGrid grid, boolean majorOnly, Path cacheDir) throws IOException {
        if (cacheDir == null) {
            return rasterize(xml, grid, majorOnly);
        }
        String layer = majorOnly ? "principais" : "todas";
        Path file = cacheDir.resolve(cacheName(xml, grid, layer));
        String key = cacheKey(xml, grid, layer);
        return PathLocks.withLock(file, () -> {
            BinaryCache.Sections cached = BinaryCache.read(file, CACHE_KIND, key);
            if (cached != null && cached.bytes("vias").length == grid.width() * grid.height()) {
                return cached.bytes("vias");
            }
            byte[] map = rasterize(xml, grid, majorOnly);
            store(file, key, new BinaryCache.Sections().put("vias", map));
            return map;
        });
    }

    private static String cacheName(Path xml, GeoGrid grid, String layer) {
        return String.format(Locale.ROOT, "%s_%.5f_%.5f_%dx%d_%.0fm_%s.bin", xml.getFileName(), grid.centerLatitude(),
                grid.centerLongitude(), grid.width(), grid.height(), grid.cellSizeMeters(), layer);
    }

    private static String cacheKey(Path xml, GeoGrid grid, String layer) throws IOException {
        return "v" + CACHE_VERSION + "|" + BinaryCache.stamp(xml) + "|" + grid + "|" + layer;
    }

    private static void store(Path file, String key, BinaryCache.Sections sections) {
        try {
            BinaryCache.write(file, CACHE_KIND, key, sections);
        } catch (IOException e) {
            // o cache é só um atalho: sem ele, a próxima abertura lê o XML de novo
            System.out.println("sem o cache binario do OpenStreetMap: " + e.getMessage());
        }
    }

    /**
     * O mapa regional guardado no cache; {@code null} se faltar uma seção, se as vias não forem da grade ou se as
     * colunas não baterem.
     */
    static Regional regionalFromCache(BinaryCache.Sections cached, GeoGrid grid) {
        String[] names;
        String[] kinds;
        double[] latitudes;
        double[] longitudes;
        byte[] roads;
        try {
            names = cached.strings("nomes");
            kinds = cached.strings("tipos");
            latitudes = cached.doubles("latitudes");
            longitudes = cached.doubles("longitudes");
            roads = cached.bytes("vias");
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (roads.length != grid.width() * grid.height() || kinds.length != names.length
                || latitudes.length != names.length || longitudes.length != names.length) {
            return null;
        }
        List<OsmXml.Place> places = new ArrayList<>(names.length);
        for (int i = 0; i < names.length; i++) {
            places.add(new OsmXml.Place(names[i], kinds[i], latitudes[i], longitudes[i]));
        }
        return new Regional(roads, places);
    }

    private static Regional readRegional(Path xml, GeoGrid grid) throws IOException {
        List<OsmXml.Place> places = new ArrayList<>();
        byte[] roads = new byte[grid.width() * grid.height()];
        OsmXml.read(xml, new OsmXml.Handler() {
            @Override
            public void way(OsmXml.Way way) {
                draw(roads, grid, way, true);
            }

            @Override
            public void place(OsmXml.Place place) {
                places.add(place);
            }
        });
        return new Regional(roads, places);
    }

    /** Desenha as feições do arquivo na grade; com {@code majorOnly}, só as vias principais (mapa regional). */
    static byte[] rasterize(Path xml, GeoGrid grid, boolean majorOnly) throws IOException {
        byte[] map = new byte[grid.width() * grid.height()];
        OsmXml.read(xml, new OsmXml.Handler() {
            @Override
            public void way(OsmXml.Way way) {
                draw(map, grid, way, majorOnly);
            }

            @Override
            public void place(OsmXml.Place place) {
            }
        });
        return map;
    }

    private static void draw(byte[] map, GeoGrid grid, OsmXml.Way way, boolean majorOnly) {
        String highway = way.tags().get("highway");
        String aeroway = way.tags().get("aeroway");
        // nas células de 30 m, a via principal e a pista ocupam duas células; nas grossas, uma
        int wide = grid.cellSizeMeters() <= 60 ? 2 : 1;
        if (highway != null && MAJOR.contains(highway) || "runway".equals(aeroway)) {
            GridRaster.line(map, grid, way.latitudes(), way.longitudes(), MAJOR_ROAD, wide);
        } else if (majorOnly) {
            return;
        } else if (highway != null && MINOR.contains(highway)) {
            GridRaster.line(map, grid, way.latitudes(), way.longitudes(), ROAD, 1);
        } else if ("aerodrome".equals(aeroway) && way.closed()) {
            GridRaster.polygon(map, grid, way.latitudes(), way.longitudes(), AIRPORT);
        } else if (ZONES.contains(way.tags().getOrDefault("landuse", "")) && way.closed()) {
            GridRaster.polygon(map, grid, way.latitudes(), way.longitudes(), ZONE);
        }
    }

    /** O Overpass responde 200 mesmo quando a consulta estoura o tempo, com um aviso no fim e os dados pela metade. */
    static boolean endsWithRuntimeError(Path file) throws IOException {
        long size = Files.size(file);
        try (var channel = Files.newByteChannel(file)) {
            channel.position(Math.max(0, size - 4096));
            var tail = java.nio.ByteBuffer.allocate((int) Math.min(size, 4096));
            channel.read(tail);
            return new String(tail.array(), 0, tail.position(), StandardCharsets.UTF_8).contains("runtime error");
        }
    }

    static String cityQuery(GeoGrid grid) {
        String box = box(grid);
        return "[out:xml][timeout:300];("
                + "way[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link"
                + "|secondary_link|tertiary_link|residential|unclassified|living_street)$\"](" + box + ");"
                + "way[\"aeroway\"~\"^(runway|aerodrome)$\"](" + box + ");"
                + "way[\"landuse\"~\"^(industrial|commercial|retail)$\"](" + box + ");"
                + ");out geom;";
    }

    static String regionalQuery(GeoGrid grid) {
        String box = box(grid);
        return "[out:xml][timeout:300];("
                + "way[\"highway\"~\"^(motorway|trunk|primary|secondary)$\"](" + box + ");"
                + "node[\"place\"~\"^(city|town|village)$\"](" + box + ");"
                + ");out geom;";
    }

    private static String box(GeoGrid grid) {
        return String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", grid.south(), grid.west(), grid.north(), grid.east());
    }

    /** Baixa uma vez por caixa e por tipo de consulta; o arquivo fica no cache com a caixa no nome. */
    private static Path download(String query, String kind, GeoGrid grid) throws IOException {
        Path file = Downloads.cacheRoot().resolve("osm")
                .resolve(kind + "_" + box(grid).replace(',', '_') + ".xml");
        if (Files.exists(file)) {
            return file;
        }
        IOException last = null;
        for (String server : OVERPASS) {
            try {
                Downloads.fetchIfMissing(URI.create(server + "?data="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8)), file);
                if (!endsWithRuntimeError(file)) {
                    return file;
                }
                Files.delete(file);
                last = new IOException("o Overpass em " + server + " parou a consulta no meio (runtime error)");
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }
}
