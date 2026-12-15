package bank.audit;
import bank.api.OperationStatus;
import bank.api.Transaction;
import bank.api.TransactionType;
import java.util.Map;

public class AuditSelfTest {
    public static void main(String[] args) {
        
        AuditJournal journal = new AuditJournal();
        journal.append(new Transaction(TransactionType.CREATE_ACCOUNT, 1L, null, 1000, OperationStatus.SUCCESS, null));
        journal.append(new Transaction(TransactionType.CREATE_ACCOUNT, 2L, null,    0, OperationStatus.SUCCESS, null));
        journal.append(new Transaction(TransactionType.TRANSFER,       1L,  2L,  300, OperationStatus.SUCCESS, null));
        journal.append(new Transaction(TransactionType.TRANSFER,       2L,  1L,  999, OperationStatus.INSUFFICIENT_FUNDS, "not enough"));

        if (journal.snapshot().size() != 4) throw new AssertionError("expected 4 records");
        if (journal.findByAccount(1L).size() != 3) throw new AssertionError("account 1 should have 3 records");
        if (journal.findByAccount(2L).size() != 3) throw new AssertionError("account 2 should have 3 records");
        var result = ReconciliationReport.reconcile(
                journal,
                Map.of(1L, 1000L, 2L, 0L),
                Map.of(1L, 700L, 2L, 300L)
        );
        if (!result.ok()) throw new AssertionError("reconcile failed: " + result.checks());
        if (!result.sumPreserved()) throw new AssertionError("sum changed");

        System.out.println("AuditSelfTest OK");
    }
}
