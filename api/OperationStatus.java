package bank.api;

public enum OperationStatus {
    SUCCESS,
    INSUFFICIENT_FUNDS,
    ACCOUNT_NOT_FOUND,
    INVALID_AMOUNT,
    SAME_ACCOUNT,
    BALANCE_OVERFLOW
}