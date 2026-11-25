package io.github.emanuxl19.pyrosim.gpu;

import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;

/**
 * Diz se há um dispositivo TornadoVM utilizável nesta máquina, para a aplicação escolher entre GPU e CPU e os
 * testes de GPU serem pulados onde não há OpenCL.
 */
public final class GpuSupport {

    private static volatile Boolean available;

    private GpuSupport() {
    }

    public static boolean isAvailable() {
        if (available == null) {
            available = probe();
        }
        return available;
    }

    /** Nome do dispositivo padrão, ou uma explicação de por que não há. */
    public static String describe() {
        try {
            return TornadoRuntimeProvider.getTornadoRuntime().getDefaultDevice().getPhysicalDevice().getDeviceName();
        } catch (Throwable t) {
            return "sem dispositivo TornadoVM: " + t;
        }
    }

    // a inicialização do runtime pode falhar com Error (biblioteca nativa ausente), não só com Exception
    private static boolean probe() {
        try {
            var runtime = TornadoRuntimeProvider.getTornadoRuntime();
            return runtime.getNumBackends() > 0 && runtime.getBackend(0).getNumDevices() > 0;
        } catch (Throwable t) {
            return false;
        }
    }
}
