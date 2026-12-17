package bank.simulation;

import bank.api.OperationStatus;
import bank.api.TransactionType;
import bank.audit.AuditJournal;
import bank.audit.ReconciliationReport;
import bank.core.Banking;
import java.util.EnumMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

public final class Main {
    public static void main(String[] args) throws Exception {
        System.out.println(runStandardScenario());
    }

    public static String runStandardScenario()
            throws InterruptedException, ExecutionException, TimeoutException {
        var config = new SimulationConfig(8, 20_000, 10_000, 60);
        var journal = new AuditJournal();
        var bank = new Banking(journal);
        for (long id = 1; id <= 100; id++) {
            bank.createAccount(id, 100_000);
        }
        var before = bank.balances();
        var result = new BankSimulation(config).run(bank);
        var after = bank.balances();
        long initial = before.values().stream().mapToLong(Long::longValue).sum();
        var report = ReconciliationReport.reconcile(journal, before, after);
        var logged = new EnumMap<OperationStatus, Integer>(OperationStatus.class);
        for (var entry : journal.snapshot()) {
            if (entry.type() == TransactionType.TRANSFER) {
                logged.merge(entry.status(), 1, Integer::sum);
            }
        }
        if (result.attempts() != config.attempts() || !logged.equals(result.counts())) {
            throw new IllegalStateException("Статистика переводов расходится с журналом");
        }
        if (!report.ok() || !before.keySet().equals(after.keySet()) || initial != report.sumActual()) {
            throw new IllegalStateException("Ошибка сверки балансов");
        }
        int rejected = result.attempts() - result.successful();
        if (rejected != logged.getOrDefault(OperationStatus.INSUFFICIENT_FUNDS, 0)) {
            throw new IllegalStateException("Неожиданные статусы переводов " + logged);
        }
        return """
                Счетов — %d, потоков — %d
                Попыток перевода — %d
                Успешно — %d
                Недостаточно средств — %d
                Сумма до запуска — %d ₽
                Сумма после запуска — %d ₽
                Время выполнения — %d мс
                Журнал и балансы всех счетов проверены.""".formatted(
                before.size(), result.workers(), result.attempts(), result.successful(),
                rejected, initial, report.sumActual(), result.elapsedMillis());
    }
}
