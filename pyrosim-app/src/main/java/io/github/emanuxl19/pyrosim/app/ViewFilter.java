package io.github.emanuxl19.pyrosim.app;

import java.time.YearMonth;

/**
 * O filtro dos focos na janela: até o dia da simulação (o padrão), só um dia escolhido ou o mês inteiro. O mês e o
 * ano escolhidos trocam o mês carregado ({@link #step}); os dias vão de 0 (o primeiro) ao último do mês.
 */
final class ViewFilter {

    /** O VIIRS começa em 2012: antes disso não há focos de 375 m. */
    static final YearMonth FIRST = YearMonth.of(2012, 1);

    enum Mode {
        UNTIL_TODAY("até o dia da simulação"),
        ONE_DAY("só o dia escolhido"),
        WHOLE_MONTH("o mês inteiro");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private final int days;
    private Mode mode = Mode.UNTIL_TODAY;
    private int day;

    ViewFilter(int days) {
        this.days = days;
    }

    Mode mode() {
        return mode;
    }

    /** Dia escolhido (0 = primeiro), o de {@link Mode#ONE_DAY} e o que brilha em {@link Mode#WHOLE_MONTH}. */
    int day() {
        return day;
    }

    /** Troca o modo; o dia escolhido começa no dia da simulação, dentro do mês. */
    void setMode(Mode mode, int simulationDay) {
        this.mode = mode;
        this.day = clamp(simulationDay);
    }

    void nextMode(int simulationDay) {
        setMode(Mode.values()[(mode.ordinal() + 1) % Mode.values().length], simulationDay);
    }

    void nextDay() {
        day = clamp(day + 1);
    }

    void previousDay() {
        day = clamp(day - 1);
    }

    /**
     * Se o foco do dia {@code markerDay} aparece, com a simulação no dia {@code simulationDay}; no fim do período, o
     * "hoje" é o último dia com foco ({@code lastDay}).
     */
    boolean shows(int markerDay, int simulationDay, boolean finished, int lastDay) {
        return switch (mode) {
            case UNTIL_TODAY -> markerDay <= (finished ? lastDay : simulationDay);
            case ONE_DAY -> markerDay == day;
            case WHOLE_MONTH -> true;
        };
    }

    /** Se o foco aparece com brilho: o de hoje, o do dia escolhido ou, no mês inteiro, o do dia escolhido. */
    boolean glows(int markerDay, int simulationDay, boolean finished, int lastDay) {
        return switch (mode) {
            case UNTIL_TODAY -> markerDay == (finished ? lastDay : simulationDay);
            case ONE_DAY, WHOLE_MONTH -> markerDay == day;
        };
    }

    /** O mês {@code months} depois (ou antes, se negativo), entre {@link #FIRST} e {@code last}. */
    static YearMonth step(YearMonth current, int months, YearMonth last) {
        YearMonth next = current.plusMonths(months);
        return next.isBefore(FIRST) ? FIRST : next.isAfter(last) ? last : next;
    }

    private int clamp(int d) {
        return Math.max(0, Math.min(days - 1, d));
    }
}
