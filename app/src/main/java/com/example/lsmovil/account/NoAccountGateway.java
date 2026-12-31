package com.example.lsmovil.account;

import android.app.Activity;

/** Used when the build has no Firebase project. */
final class NoAccountGateway implements AccountGateway {
    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean googleAvailable() {
        return false;
    }

    @Override
    public AccountUser user() {
        return null;
    }

    @Override
    public void signIn(String email, String password, Callback<AccountUser> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void signUp(String name, String email, String password, Callback<AccountUser> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void signInWithGoogle(Activity activity, Callback<AccountUser> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void sendPasswordReset(String email, Callback<Void> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void signOut() {
    }

    @Override
    public void deleteAccount(Activity activity, String password, Callback<Void> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void readBackup(Callback<String> done) {
        done.onError(AccountError.UNKNOWN);
    }

    @Override
    public void writeBackup(String json, Callback<Void> done) {
        done.onError(AccountError.UNKNOWN);
    }
}
