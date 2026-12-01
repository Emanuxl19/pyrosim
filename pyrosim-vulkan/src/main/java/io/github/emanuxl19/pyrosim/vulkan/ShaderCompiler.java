package io.github.emanuxl19.pyrosim.vulkan;

import static org.lwjgl.util.shaderc.Shaderc.shaderc_compilation_status_success;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compile_into_spv;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compile_options_initialize;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compile_options_release;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compile_options_set_target_env;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compiler_initialize;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_compiler_release;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_env_version_vulkan_1_3;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_glsl_fragment_shader;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_glsl_vertex_shader;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_result_get_bytes;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_result_get_compilation_status;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_result_get_error_message;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_result_release;
import static org.lwjgl.util.shaderc.Shaderc.shaderc_target_env_vulkan;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.BufferUtils;

/** Compila GLSL para SPIR-V em tempo de execução com o shaderc: não precisa do Vulkan SDK instalado. */
public final class ShaderCompiler {

    private static final int SPIRV_MAGIC = 0x07230203;
    // entra no nome do arquivo do cache: mudar o alvo ou o formato muda o nome
    private static final String CACHE_VERSION = "spirv v1 vulkan 1.3";
    private static final AtomicInteger COMPILATIONS = new AtomicInteger();

    private ShaderCompiler() {
    }

    public static ByteBuffer compileResource(String path) {
        return compile(source(path), path);
    }

    /**
     * O SPIR-V do shader, lido de {@code cacheDir} se já estiver lá, compilado e guardado se não (fase 35: o shaderc
     * levava uns 1,1 s em toda abertura). O nome do arquivo é o SHA-256 do texto, do caminho e do alvo: um shader
     * mudado ganha outro arquivo. Sem pasta, compila sempre.
     */
    public static ByteBuffer compileResource(String path, Path cacheDir) {
        return compileCached(source(path), path, cacheDir);
    }

    /** O mesmo para um texto qualquer: {@code name} dá o estágio pela extensão e entra no nome do arquivo. */
    static ByteBuffer compileCached(String source, String path, Path cacheDir) {
        if (cacheDir == null) {
            return compile(source, path);
        }
        // a versão da LWJGL (e do shaderc dela) entra no nome: outro shaderc pode gerar outro SPIR-V
        Path file = cacheDir.resolve(sha256(CACHE_VERSION + "|" + org.lwjgl.Version.getVersion() + "|" + path + "|"
                + source) + ".spv");
        byte[] cached = readValid(file);
        if (cached != null) {
            return BufferUtils.createByteBuffer(cached.length).put(cached).flip();
        }
        ByteBuffer spirv = compile(source, path);
        byte[] bytes = new byte[spirv.remaining()];
        spirv.duplicate().get(bytes);
        try {
            Files.createDirectories(cacheDir);
            Path temporary = Files.createTempFile(cacheDir, "spirv", ".part");
            try {
                Files.write(temporary, bytes);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            // o cache é só um atalho: sem ele, a próxima abertura compila de novo
            System.out.println("sem o cache dos shaders: " + e.getMessage());
        }
        return spirv;
    }

    /** Quantas vezes o shaderc compilou, desde o começo do processo (para os testes do cache). */
    static int compilations() {
        return COMPILATIONS.get();
    }

    private static String source(String path) {
        try (InputStream in = ShaderCompiler.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("shader não encontrado: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Os bytes do arquivo, se for SPIR-V (a marca no começo, o tamanho múltiplo de 4); {@code null} se não. */
    private static byte[] readValid(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            boolean valid = bytes.length >= 20 && bytes.length % 4 == 0
                    && ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(0) == SPIRV_MAGIC;
            return valid ? bytes : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param name nome do arquivo; a extensão (.vert ou .frag) define o estágio */
    public static ByteBuffer compile(String source, String name) {
        int kind;
        if (name.endsWith(".vert")) {
            kind = shaderc_glsl_vertex_shader;
        } else if (name.endsWith(".frag")) {
            kind = shaderc_glsl_fragment_shader;
        } else {
            throw new IllegalArgumentException("extensão de shader desconhecida: " + name);
        }

        COMPILATIONS.incrementAndGet();
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_3);
            long result = shaderc_compile_into_spv(compiler, source, kind, name, "main", options);
            try {
                if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                    throw new IllegalStateException("falha ao compilar " + name + ": "
                            + shaderc_result_get_error_message(result));
                }
                ByteBuffer bytes = java.util.Objects.requireNonNull(shaderc_result_get_bytes(result),
                        () -> "o shaderc não devolveu o SPIR-V de " + name);
                ByteBuffer copy = BufferUtils.createByteBuffer(bytes.remaining());
                copy.put(bytes).flip();
                return copy;
            } finally {
                shaderc_result_release(result);
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }
}
