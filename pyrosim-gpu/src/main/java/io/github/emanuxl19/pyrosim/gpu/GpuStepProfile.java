package io.github.emanuxl19.pyrosim.gpu;

/**
 * Para onde foi o tempo de um passo na GPU, segundo o profiler do TornadoVM. Tempos em nanossegundos.
 *
 * @param kernelNanos      execução do kernel no dispositivo
 * @param toDeviceNanos    cópia do host para a GPU
 * @param toHostNanos      cópia da GPU para o host
 * @param totalNanos       tempo total do execute(), incluindo despacho
 * @param bytesToDevice    bytes enviados à GPU
 * @param bytesToHost      bytes trazidos da GPU
 */
public record GpuStepProfile(long kernelNanos, long toDeviceNanos, long toHostNanos, long totalNanos,
                             long bytesToDevice, long bytesToHost) {
}
