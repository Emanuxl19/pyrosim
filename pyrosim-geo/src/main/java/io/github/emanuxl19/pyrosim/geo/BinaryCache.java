package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * Arrays já prontos, guardados num arquivo e lidos direto do disco (fase 33): o que a abertura da janela decodificava a
 * cada vez (o WorldCover, os PNGs do relevo, o CSV do INPE, o XML do Overpass) sai daqui em milissegundos.
 * <p>
 * Um arquivo tem um tipo, uma chave (os arquivos de origem, a grade e a versão da conta que gerou os arrays) e seções com
 * nome. A leitura mapeia o arquivo ({@link FileChannel#map(FileChannel.MapMode, long, long, Arena)}) numa arena
 * confinada, copia as seções para arrays e fecha a arena antes de devolver: o arquivo deixa de estar mapeado e pode ser
 * trocado ou apagado (no Windows, um arquivo mapeado não pode). A gravação vai para um temporário, trocado de uma vez no
 * fim. Os números ficam em little-endian.
 */
public final class BinaryCache {

    /** "PYBC" em little-endian. */
    private static final int MAGIC = 0x43425950;
    private static final int VERSION = 1;
    /** Mais seções que isso num arquivo é sinal de arquivo estragado. */
    private static final int MAX_SECTIONS = 4096;
    private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final ValueLayout.OfFloat FLOAT =
            ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final ValueLayout.OfDouble DOUBLE =
            ValueLayout.JAVA_DOUBLE_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final byte BYTES = 1;
    private static final byte INTS = 2;
    private static final byte LONGS = 3;
    private static final byte FLOATS = 4;
    private static final byte DOUBLES = 5;
    private static final byte STRINGS = 6;

    private BinaryCache() {
    }

    /** As seções de um arquivo, cada uma um array com nome, na ordem em que entraram. */
    public static final class Sections {

        private final Map<String, Object> arrays = new LinkedHashMap<>();

        public Sections put(String name, byte[] values) {
            return add(name, values);
        }

        public Sections put(String name, int[] values) {
            return add(name, values);
        }

        public Sections put(String name, long[] values) {
            return add(name, values);
        }

        public Sections put(String name, float[] values) {
            return add(name, values);
        }

        public Sections put(String name, double[] values) {
            return add(name, values);
        }

        public Sections put(String name, String[] values) {
            for (String v : values) {
                Objects.requireNonNull(v, "texto nulo na seção " + name);
            }
            return add(name, values);
        }

        private Sections add(String name, Object values) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(values, name);
            if (arrays.containsKey(name)) {
                throw new IllegalArgumentException("a seção " + name + " já existe");
            }
            arrays.put(name, values);
            return this;
        }

        public byte[] bytes(String name) {
            return get(name, byte[].class);
        }

        public int[] ints(String name) {
            return get(name, int[].class);
        }

        public long[] longs(String name) {
            return get(name, long[].class);
        }

        public float[] floats(String name) {
            return get(name, float[].class);
        }

        public double[] doubles(String name) {
            return get(name, double[].class);
        }

        public String[] strings(String name) {
            return get(name, String[].class);
        }

        private <T> T get(String name, Class<T> type) {
            Object values = arrays.get(name);
            if (!type.isInstance(values)) {
                throw new IllegalArgumentException("o cache não tem a seção " + name + " do tipo "
                        + type.getSimpleName());
            }
            return type.cast(values);
        }
    }

    /** O cache está ligado, a menos que a propriedade {@code pyrosim.cache.binario} diga {@code off}. */
    public static boolean enabled() {
        return enabled(System.getProperty("pyrosim.cache.binario"));
    }

    static boolean enabled(String property) {
        return !"off".equalsIgnoreCase(property);
    }

    /** A pasta de um tipo de produto, {@code <cache>/binario/<tipo>}, ou {@code null} com o cache desligado. */
    public static Path dir(String kind) {
        return enabled() ? Downloads.cacheRoot().resolve("binario").resolve(kind) : null;
    }

    /** O carimbo dos arquivos de origem: o nome, o tamanho e a data de cada um; arquivo ausente entra como ausente. */
    public static String stamp(Path... files) throws IOException {
        StringJoiner stamp = new StringJoiner(";");
        for (Path f : files) {
            String name = String.valueOf(f.getFileName());
            if (!Files.exists(f)) {
                stamp.add(name + ":ausente");
                continue;
            }
            BasicFileAttributes attributes = Files.readAttributes(f, BasicFileAttributes.class);
            stamp.add(name + ":" + attributes.size() + ":" + attributes.lastModifiedTime().toMillis());
        }
        return stamp.toString();
    }

    private record Entry(String name, byte type, long elements, byte[] encodedName, long bytes) {
    }

    /** Grava as seções com o tipo e a chave; o arquivo só aparece completo. */
    public static void write(Path file, String kind, String key, Sections sections) throws IOException {
        byte[] kindBytes = kind.getBytes(StandardCharsets.UTF_8);
        byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
        List<Entry> entries = new ArrayList<>();
        long header = 4 + 4 + 4 + kindBytes.length + 4 + keyBytes.length + 4;
        for (var section : sections.arrays.entrySet()) {
            byte[] name = section.getKey().getBytes(StandardCharsets.UTF_8);
            Object values = section.getValue();
            Entry entry = switch (values) {
                case byte[] v -> new Entry(section.getKey(), BYTES, v.length, name, v.length);
                case int[] v -> new Entry(section.getKey(), INTS, v.length, name, 4L * v.length);
                case long[] v -> new Entry(section.getKey(), LONGS, v.length, name, 8L * v.length);
                case float[] v -> new Entry(section.getKey(), FLOATS, v.length, name, 4L * v.length);
                case double[] v -> new Entry(section.getKey(), DOUBLES, v.length, name, 8L * v.length);
                case String[] v -> new Entry(section.getKey(), STRINGS, v.length, name, stringBytes(v));
                default -> throw new IllegalArgumentException("tipo de seção não suportado: " + values.getClass());
            };
            entries.add(entry);
            header += 4 + name.length + 1 + 8 + 8 + 8;
        }
        long[] offsets = new long[entries.size()];
        long position = align(header);
        for (int i = 0; i < entries.size(); i++) {
            offsets[i] = position;
            position = align(position + entries.get(i).bytes());
        }
        long total = position;

        Path parent = file.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("o cache precisa de uma pasta: " + file);
        }
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, String.valueOf(file.getFileName()), ".part");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.READ, StandardOpenOption.WRITE);
                 Arena arena = Arena.ofConfined()) {
                MemorySegment out = channel.map(FileChannel.MapMode.READ_WRITE, 0, total, arena);
                long p = 0;
                out.set(INT, p, MAGIC);
                out.set(INT, p + 4, VERSION);
                p = putBytes(out, 8, kindBytes);
                p = putBytes(out, p, keyBytes);
                out.set(INT, p, entries.size());
                p += 4;
                for (int i = 0; i < entries.size(); i++) {
                    Entry e = entries.get(i);
                    p = putBytes(out, p, e.encodedName());
                    out.set(ValueLayout.JAVA_BYTE, p, e.type());
                    out.set(LONG, p + 1, e.elements());
                    out.set(LONG, p + 9, offsets[i]);
                    out.set(LONG, p + 17, e.bytes());
                    p += 25;
                }
                for (int i = 0; i < entries.size(); i++) {
                    writeValues(out, offsets[i], sections.arrays.get(entries.get(i).name()));
                }
                out.force();
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static long stringBytes(String[] values) {
        long bytes = 0;
        for (String v : values) {
            bytes += 4 + v.getBytes(StandardCharsets.UTF_8).length;
        }
        return bytes;
    }

    private static long align(long position) {
        return (position + 7) & ~7L;
    }

    private static long putBytes(MemorySegment out, long position, byte[] bytes) {
        out.set(INT, position, bytes.length);
        MemorySegment.copy(bytes, 0, out, ValueLayout.JAVA_BYTE, position + 4, bytes.length);
        return position + 4 + bytes.length;
    }

    private static void writeValues(MemorySegment out, long offset, Object values) {
        switch (values) {
            case byte[] v -> MemorySegment.copy(v, 0, out, ValueLayout.JAVA_BYTE, offset, v.length);
            case int[] v -> MemorySegment.copy(v, 0, out, INT, offset, v.length);
            case long[] v -> MemorySegment.copy(v, 0, out, LONG, offset, v.length);
            case float[] v -> MemorySegment.copy(v, 0, out, FLOAT, offset, v.length);
            case double[] v -> MemorySegment.copy(v, 0, out, DOUBLE, offset, v.length);
            case String[] v -> {
                long p = offset;
                for (String s : v) {
                    p = putBytes(out, p, s.getBytes(StandardCharsets.UTF_8));
                }
            }
            default -> throw new IllegalStateException("tipo de seção não suportado: " + values.getClass());
        }
    }

    /**
     * As seções do arquivo, se ele existe e é deste tipo, desta chave e desta versão do formato; {@code null} se não
     * existe, é de outro tipo ou de outra chave, ou está cortado ou estragado (quem chama refaz os arrays).
     */
    public static Sections read(Path file, String kind, String key) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
             Arena arena = Arena.ofConfined()) {
            long size = channel.size();
            if (size < 8) {
                return null;
            }
            MemorySegment in = channel.map(FileChannel.MapMode.READ_ONLY, 0, size, arena);
            if (in.get(INT, 0) != MAGIC || in.get(INT, 4) != VERSION) {
                return null;
            }
            long[] cursor = {8};
            if (!kind.equals(readString(in, cursor)) || !key.equals(readString(in, cursor))) {
                return null;
            }
            int count = in.get(INT, cursor[0]);
            cursor[0] += 4;
            if (count < 0 || count > MAX_SECTIONS) {
                return null;
            }
            Sections sections = new Sections();
            for (int i = 0; i < count; i++) {
                String name = readString(in, cursor);
                byte type = in.get(ValueLayout.JAVA_BYTE, cursor[0]);
                long elements = in.get(LONG, cursor[0] + 1);
                long offset = in.get(LONG, cursor[0] + 9);
                long bytes = in.get(LONG, cursor[0] + 17);
                cursor[0] += 25;
                if (elements < 0 || elements > Integer.MAX_VALUE - 8 || offset < 0 || bytes < 0
                        || offset > size - bytes) {
                    return null;
                }
                sections.add(name, readValues(in, type, (int) elements, offset, bytes));
            }
            return sections;
        } catch (IOException | RuntimeException e) {
            // arquivo cortado (acesso fora do segmento), estragado ou de outro formato: quem chama refaz
            return null;
        }
    }

    private static String readString(MemorySegment in, long[] cursor) {
        int length = in.get(INT, cursor[0]);
        if (length < 0 || length > in.byteSize() - cursor[0] - 4) {
            throw new IndexOutOfBoundsException("texto além do fim do arquivo");
        }
        byte[] bytes = new byte[length];
        MemorySegment.copy(in, ValueLayout.JAVA_BYTE, cursor[0] + 4, bytes, 0, length);
        cursor[0] += 4 + length;
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static Object readValues(MemorySegment in, byte type, int elements, long offset, long bytes) {
        long expected = switch (type) {
            case BYTES -> elements;
            case INTS, FLOATS -> 4L * elements;
            case LONGS, DOUBLES -> 8L * elements;
            // cada texto tem ao menos os 4 bytes do tamanho: uma contagem maior é arquivo estragado, não um array gigante
            case STRINGS -> 4L * elements <= bytes ? bytes : -1;
            default -> throw new IllegalArgumentException("tipo de seção desconhecido: " + type);
        };
        if (expected != bytes) {
            throw new IllegalArgumentException("seção com " + bytes + " bytes para " + elements + " valores");
        }
        return switch (type) {
            case BYTES -> {
                byte[] v = new byte[elements];
                MemorySegment.copy(in, ValueLayout.JAVA_BYTE, offset, v, 0, elements);
                yield v;
            }
            case INTS -> {
                int[] v = new int[elements];
                MemorySegment.copy(in, INT, offset, v, 0, elements);
                yield v;
            }
            case LONGS -> {
                long[] v = new long[elements];
                MemorySegment.copy(in, LONG, offset, v, 0, elements);
                yield v;
            }
            case FLOATS -> {
                float[] v = new float[elements];
                MemorySegment.copy(in, FLOAT, offset, v, 0, elements);
                yield v;
            }
            case DOUBLES -> {
                double[] v = new double[elements];
                MemorySegment.copy(in, DOUBLE, offset, v, 0, elements);
                yield v;
            }
            default -> {
                String[] v = new String[elements];
                MemorySegment slice = in.asSlice(offset, bytes);
                long[] cursor = {0};
                for (int i = 0; i < elements; i++) {
                    v[i] = readString(slice, cursor);
                }
                yield v;
            }
        };
    }
}
