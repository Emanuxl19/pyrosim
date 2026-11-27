package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Lê o XML do Overpass (OpenStreetMap, com {@code out geom}) em fluxo: cada via é entregue com as tags e a geometria
 * assim que termina, sem montar a árvore do arquivo inteiro na memória (o de Manaus tem dezenas de MB).
 */
public final class OsmXml {

    /** Uma via (way) do OSM: tags e pontos em latitude e longitude. */
    public record Way(Map<String, String> tags, double[] latitudes, double[] longitudes) {
        /** Se o último ponto repete o primeiro: um polígono. */
        public boolean closed() {
            int n = latitudes.length;
            return n >= 4 && latitudes[0] == latitudes[n - 1] && longitudes[0] == longitudes[n - 1];
        }
    }

    /** Um lugar com nome ({@code place} = city, town, village...). */
    public record Place(String name, String kind, double latitude, double longitude) {
    }

    /** Quem recebe as vias e os lugares, na ordem do arquivo. */
    public interface Handler {
        void way(Way way);

        void place(Place place);
    }

    private OsmXml() {
    }

    public static void read(Path xml, Handler handler) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        // o arquivo é de dados: sem entidades externas nem DTD
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try (InputStream in = Files.newInputStream(xml)) {
            XMLStreamReader reader = factory.createXMLStreamReader(in);
            try {
                parse(reader, handler);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new IOException("XML do Overpass inválido: " + xml, e);
        }
    }

    private static void parse(XMLStreamReader reader, Handler handler) throws XMLStreamException {
        Map<String, String> tags = null;
        double[] lats = new double[64];
        double[] lons = new double[64];
        int points = 0;
        boolean inWay = false;
        boolean inNode = false;
        double nodeLat = 0;
        double nodeLon = 0;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "way" -> {
                        inWay = true;
                        tags = new HashMap<>();
                        points = 0;
                    }
                    case "node" -> {
                        inNode = true;
                        tags = null;
                        nodeLat = Double.parseDouble(reader.getAttributeValue(null, "lat"));
                        nodeLon = Double.parseDouble(reader.getAttributeValue(null, "lon"));
                    }
                    case "nd" -> {
                        if (inWay && reader.getAttributeValue(null, "lat") != null) {
                            if (points == lats.length) {
                                lats = Arrays.copyOf(lats, points * 2);
                                lons = Arrays.copyOf(lons, points * 2);
                            }
                            lats[points] = Double.parseDouble(reader.getAttributeValue(null, "lat"));
                            lons[points] = Double.parseDouble(reader.getAttributeValue(null, "lon"));
                            points++;
                        }
                    }
                    case "tag" -> {
                        if (inWay || inNode) {
                            if (tags == null) {
                                tags = new HashMap<>();
                            }
                            tags.put(reader.getAttributeValue(null, "k"), reader.getAttributeValue(null, "v"));
                        }
                    }
                    default -> {
                    }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "way" -> {
                        handler.way(new Way(tags, Arrays.copyOf(lats, points), Arrays.copyOf(lons, points)));
                        inWay = false;
                    }
                    case "node" -> {
                        if (tags != null && tags.containsKey("place") && tags.containsKey("name")) {
                            handler.place(new Place(tags.get("name"), tags.get("place"), nodeLat, nodeLon));
                        }
                        inNode = false;
                    }
                    default -> {
                    }
                }
            }
        }
    }
}
