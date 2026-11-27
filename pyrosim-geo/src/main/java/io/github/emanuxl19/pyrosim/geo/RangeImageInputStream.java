package io.github.emanuxl19.pyrosim.geo;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.stream.ImageInputStreamImpl;

/**
 * Fluxo para o leitor TIFF do Java que busca o arquivo remoto aos pedaços (HTTP Range), só os pedaços que o leitor
 * pede. Um bloco do WorldCover é um GeoTIFF otimizado para a nuvem (COG): as tags de todos os níveis e o nível mais
 * reduzido ficam no começo do arquivo, então o nível de ~600 m sai num pedido de 64 KB em vez dos 15 a 35 MB do
 * arquivo inteiro (fase 22). Cada pedaço lido fica na memória até o fluxo fechar.
 */
final class RangeImageInputStream extends ImageInputStreamImpl {

    /** Pedaço do arquivo remoto e o tamanho do arquivo inteiro. */
    record Chunk(byte[] bytes, long total) {
    }

    /** O arquivo remoto. */
    interface Source {
        /** Até {@code length} bytes a partir de {@code offset}; menos só no fim do arquivo. */
        Chunk read(long offset, int length) throws IOException;
    }

    static final int DEFAULT_BLOCK = 64 * 1024;

    private final Source source;
    private final int block;
    private final Map<Long, byte[]> blocks = new HashMap<>();
    private long total = -1;
    private int requests;

    RangeImageInputStream(Source source) {
        this(source, DEFAULT_BLOCK);
    }

    RangeImageInputStream(Source source, int block) {
        this.source = source;
        this.block = block;
    }

    /** Quantos pedidos foram feitos ao arquivo remoto. */
    int requests() {
        return requests;
    }

    private byte[] blockAt(long index) throws IOException {
        byte[] bytes = blocks.get(index);
        if (bytes == null) {
            Chunk chunk = source.read(index * block, block);
            requests++;
            total = chunk.total();
            bytes = chunk.bytes();
            blocks.put(index, bytes);
        }
        return bytes;
    }

    @Override
    public long length() {
        if (total < 0) {
            try {
                blockAt(0);
            } catch (IOException e) {
                return -1;
            }
        }
        return total;
    }

    @Override
    public int read() throws IOException {
        bitOffset = 0;
        if (total >= 0 && streamPos >= total) {
            return -1;
        }
        byte[] bytes = blockAt(streamPos / block);
        int offset = (int) (streamPos % block);
        if (offset >= bytes.length) {
            return -1;
        }
        streamPos++;
        return bytes[offset] & 0xFF;
    }

    @Override
    public int read(byte[] target, int off, int len) throws IOException {
        bitOffset = 0;
        if (len == 0) {
            return 0;
        }
        int done = 0;
        while (done < len) {
            if (total >= 0 && streamPos >= total) {
                break;
            }
            byte[] bytes = blockAt(streamPos / block);
            int offset = (int) (streamPos % block);
            if (offset >= bytes.length) {
                break;
            }
            int count = Math.min(len - done, bytes.length - offset);
            System.arraycopy(bytes, offset, target, off + done, count);
            done += count;
            streamPos += count;
        }
        return done == 0 ? -1 : done;
    }

    @Override
    public void close() throws IOException {
        super.close();
        blocks.clear();
    }
}
