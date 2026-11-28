package io.github.emanuxl19.pyrosim.app;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * O véu de fumaça na janela: acompanha o cálculo do mês em segundo plano ({@link SmokeMonth}), diz quando o véu
 * muda (outro dia do filtro, outro mês) e o que o HUD mostra. Sem Vulkan: o {@link FireViewer} só copia os bytes.
 */
final class SmokeLayer {

    /** O que o HUD mostra: um aviso enquanto não há fumaça, ou o mês e o dia do véu. */
    record Info(String status, SmokeMonth smoke, int day, String dayLabel) {
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private YearMonth month;
    private Future<SmokeMonth> pending;
    private SmokeMonth smoke;
    private String status;
    private SmokeMonth uploaded;
    private int uploadedDay;
    private boolean clearPending;

    /** Começa a esperar a fumaça de outro mês: o véu do anterior sai da tela no próximo {@link #cleared}. */
    void start(YearMonth month, Future<SmokeMonth> future) {
        if (pending != null) {
            // o mês anterior ainda calculava: não fica na fila na frente do novo
            pending.cancel(true);
        }
        this.month = month;
        this.pending = future;
        clearPending |= uploaded != null;
        smoke = null;
        uploaded = null;
        status = String.format(Locale.ROOT, "Fumaça de %02d/%d: calculando os puffs em segundo plano...",
                month.getMonthValue(), month.getYear());
    }

    /** Na linha de desenho: pega o resultado, se o cálculo terminou. */
    void poll() {
        if (pending == null || !pending.isDone()) {
            return;
        }
        String prefix = String.format(Locale.ROOT, "Fumaça de %02d/%d: ", month.getMonthValue(), month.getYear());
        try {
            smoke = pending.get();
            status = smoke == null ? prefix + "sem focos publicados ainda" : null;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            String message = String.valueOf(cause.getMessage());
            // a mensagem pode trazer um endereço inteiro: no painel, só o começo
            status = prefix + "sem fumaça (" + (message.length() > 60 ? message.substring(0, 60) + "..." : message)
                    + ")";
        } catch (CancellationException e) {
            status = prefix + "cálculo cancelado";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pending = null;
        }
    }

    /** Se a fumaça de um mês ainda está sendo esperada. */
    boolean calculating() {
        return pending != null;
    }

    /** Se o véu do mês anterior precisa sair da tela (uma vez por troca de mês). */
    boolean cleared() {
        boolean c = clearPending;
        clearPending = false;
        return c;
    }

    /** A opacidade do véu, só quando o dia do filtro ou o mês mudou; {@code null} se não mudou ou não há fumaça. */
    byte[] veilIfChanged(ViewFilter filter, int simulationDay, boolean finished) {
        if (smoke == null) {
            return null;
        }
        int day = SmokeMonth.dayToShow(filter, simulationDay, finished, smoke.days());
        if (smoke == uploaded && day == uploadedDay) {
            return null;
        }
        uploaded = smoke;
        uploadedDay = day;
        return SmokeVeil.encode(smoke.field(day));
    }

    /** O que o HUD mostra no dia do filtro. */
    Info info(ViewFilter filter, int simulationDay, boolean finished) {
        if (smoke == null) {
            return new Info(status, null, 0, null);
        }
        int day = SmokeMonth.dayToShow(filter, simulationDay, finished, smoke.days());
        return new Info(null, smoke, day, day == SmokeMonth.MONTH_MEAN ? "média do mês"
                : smoke.month.atDay(day + 1).format(DAY));
    }
}
