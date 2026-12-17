package bank.simulation;

import bank.api.OperationStatus;
import bank.audit.AuditJournal;
import bank.audit.ReconciliationReport;
import bank.core.Banking;
import java.util.Map;
import java.util.concurrent.ExecutionException;

public final class SimulationSelfTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        var journal = new AuditJournal();
        var bank = new Banking(journal);
        bank.createAccount(7, 100);
        bank.createAccount(42, 0);
        check(bank.deposit(7, 20) == OperationStatus.SUCCESS, "Пополнение");
        check(bank.withdraw(7, 10) == OperationStatus.SUCCESS, "Снятие");
        check(bank.withdraw(7, 111) == OperationStatus.INSUFFICIENT_FUNDS, "Перерасход");
        check(bank.transfer(7, 42, 111, "") == OperationStatus.INSUFFICIENT_FUNDS, "Отказ");
        check(bank.balances().equals(Map.of(7L, 110L, 42L, 0L)), "Баланс после отказа");

        var config = new SimulationConfig(8, 20_003, 150, 30);
        var result = new BankSimulation(config).run(bank);
        var balances = bank.balances();
        check(result.attempts() == 20_003 && result.workers() == 8, "Распределение задач");
        check(journal.snapshot().size() == 20_009, "Число записей журнала");
        check(balances.get(7L) + balances.get(42L) == 110, "Сохранение суммы");
        check(ReconciliationReport.reconcile(journal, Map.of(), balances).ok(), "Сверка счетов");
        for (var tx : journal.snapshot().subList(6, 20_009)) {
            check(!tx.fromAccountId().equals(tx.toAccountId()), "Перевод себе");
            check(tx.amount() >= 1 && tx.amount() <= 150, "Диапазон сумм");
        }

        var overflow = new Banking(new AuditJournal());
        overflow.createAccount(1, 1);
        overflow.createAccount(2, Long.MAX_VALUE);
        check(overflow.transfer(1, 2, 1, "") == OperationStatus.BALANCE_OVERFLOW, "Переполнение");
        check(overflow.balances().get(1L) == 1, "Возврат средств");

        var broken = new Banking(new AuditJournal()) {
            @Override
            public OperationStatus transfer(long from, long to, long amount, String message) {
                throw new IllegalStateException("test");
            }
        };
        broken.createAccount(1, 0);
        broken.createAccount(2, 0);
        try {
            new BankSimulation(config).run(broken);
            throw new AssertionError("Потеряно исключение рабочего потока");
        } catch (ExecutionException e) {
            check(e.getCause() instanceof IllegalStateException, "Причина ошибки");
        }
        System.out.println("SimulationSelfTest OK");
    }
}
