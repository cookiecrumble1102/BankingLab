package bank.api;

public record Transaction(
        TransactionType type,
        Long fromAccountId,
        Long toAccountId,
        long amount,
        OperationStatus status,
        String message
) {}