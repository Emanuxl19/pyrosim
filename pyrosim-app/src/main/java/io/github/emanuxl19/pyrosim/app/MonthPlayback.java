package io.github.emanuxl19.pyrosim.app;

import io.github.emanuxl19.pyrosim.core.FireSimulation;
import io.github.emanuxl19.pyrosim.core.Weather;
import java.util.function.IntFunction;

/**
 * Um mês passo a passo: na virada de cada dia, troca o vento e a umidade e acende as células do dia. É o laço do
 * replay e da previsão ({@link MonthScenario}) e o relógio da janela 3D, para os dois darem o mesmo resultado.
 */
final class MonthPlayback {

    private final FireSimulation engine;
    private final int width;
    private final Weather[] dailyWind;
    private final float[] moistureFactors;
    private final int stepsPerDay;
    private final IntFunction<int[]> ignitionsOfDay;
    private long step;

    /**
     * @param width          largura da grade, para converter as células do dia ({@code y * largura + x})
     * @param ignitionsOfDay células a acender no início de cada dia (0 = primeiro), chamado uma vez por dia, em ordem
     */
    MonthPlayback(FireSimulation engine, int width, Weather[] dailyWind, float[] moistureFactors, int stepsPerDay,
                  IntFunction<int[]> ignitionsOfDay) {
        if (dailyWind.length != moistureFactors.length) {
            throw new IllegalArgumentException("um vento e um fator de umidade por dia: " + dailyWind.length + " e "
                    + moistureFactors.length);
        }
        if (stepsPerDay < 1) {
            throw new IllegalArgumentException("passos por dia precisa ser pelo menos 1: " + stepsPerDay);
        }
        this.engine = engine;
        this.width = width;
        this.dailyWind = dailyWind;
        this.moistureFactors = moistureFactors;
        this.stepsPerDay = stepsPerDay;
        this.ignitionsOfDay = ignitionsOfDay;
    }

    int days() {
        return dailyWind.length;
    }

    /** Dia do próximo passo (0 = primeiro); {@link #days()} depois do último. */
    int day() {
        return (int) Math.min(step / stepsPerDay, days());
    }

    boolean finished() {
        return step >= (long) days() * stepsPerDay;
    }

    /** Dá um passo, trocando o tempo e acendendo as células se for a virada do dia; {@code false} se o mês acabou. */
    boolean step() {
        if (finished()) {
            return false;
        }
        if (step % stepsPerDay == 0) {
            int d = (int) (step / stepsPerDay);
            Weather wind = dailyWind[d];
            engine.setWeather(new Weather(wind.windX(), wind.windY(), moistureFactors[d]));
            for (int cell : ignitionsOfDay.apply(d)) {
                engine.ignite(cell % width, cell / width);
            }
        }
        engine.step();
        step++;
        return true;
    }

    /** Volta ao início do mês, sem fogo. */
    void reset() {
        engine.reset();
        step = 0;
    }
}
