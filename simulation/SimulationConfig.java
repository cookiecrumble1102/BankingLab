package bank.simulation;

public record SimulationConfig(int threads, int attempts, long maxAmount, int timeoutSeconds) {
    public SimulationConfig {
        if (threads < 1 || attempts < 1 || maxAmount < 1 || timeoutSeconds < 1) {
            throw new IllegalArgumentException("Параметры симуляции должны быть положительными");
        }
    }
}
