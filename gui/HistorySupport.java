package bank.gui;

import bank.api.*;
import java.util.*;

/** Projects audit records into the selected account's history; never changes balances. */
final class HistorySupport {
    static boolean successful(Transaction t) {
        return t.status() == OperationStatus.SUCCESS ||
            (t.type() == TransactionType.CREATE_ACCOUNT && t.status() == null);
    }
    static boolean incoming(Transaction t, long account) {
        return switch (t.type()) {
            case CREATE_ACCOUNT, DEPOSIT -> Objects.equals(t.fromAccountId(), account);
            case WITHDRAW -> false;
            case TRANSFER -> !Objects.equals(t.fromAccountId(), account) && Objects.equals(t.toAccountId(), account);
        };
    }
    static List<Transaction> forAccount(List<Transaction> source, long account, String filter) {
        List<Transaction> result = new ArrayList<>();
        for (int i = source.size()-1; i >= 0; i--) {
            Transaction t = source.get(i);
            boolean own = Objects.equals(t.fromAccountId(), account);
            boolean received = t.type() == TransactionType.TRANSFER && successful(t) && Objects.equals(t.toAccountId(), account);
            if (!own && !received) continue;
            if (filter.equals("Входящие") && !incoming(t, account)) continue;
            if (filter.equals("Исходящие") && incoming(t, account)) continue;
            result.add(t);
        }
        return List.copyOf(result);
    }
}
