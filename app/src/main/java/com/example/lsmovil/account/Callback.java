package com.example.lsmovil.account;

/** Result of an account operation. Always called on the main thread, exactly once. */
public interface Callback<T> {
    void onSuccess(T value);

    void onError(AccountError error);
}
