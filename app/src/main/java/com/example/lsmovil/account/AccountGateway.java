package com.example.lsmovil.account;

import android.app.Activity;

/** Optional account and online backup. The app never depends on it to teach. */
public interface AccountGateway {
    /** False when the app was built without a Firebase project. */
    boolean available();

    boolean googleAvailable();

    /** Current user, or null. */
    AccountUser user();

    void signIn(String email, String password, Callback<AccountUser> done);

    void signUp(String name, String email, String password, Callback<AccountUser> done);

    void signInWithGoogle(Activity activity, Callback<AccountUser> done);

    void sendPasswordReset(String email, Callback<Void> done);

    void signOut();

    /** @param password required for password accounts, ignored for Google accounts */
    void deleteAccount(Activity activity, String password, Callback<Void> done);

    /** Backup text of the current user, or null when there is none yet. */
    void readBackup(Callback<String> done);

    void writeBackup(String json, Callback<Void> done);
}
