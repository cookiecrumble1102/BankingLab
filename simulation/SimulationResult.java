package bank.simulation;

import bank.api.OperationStatus;
import java.util.Map;

public record SimulationResult(int workers, Map<OperationStatus, Integer> counts, long elapsedMillis) {
    public SimulationResult {
        counts = Map.copyOf(counts);
    }

    public int attempts() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int successful() {
        return counts.getOrDefault(OperationStatus.SUCCESS, 0);
    }
}
