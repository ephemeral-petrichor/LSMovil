package com.example.lsmovil.account;

/** Who is signed in. */
public final class AccountUser {
    public final String uid;
    public final String name;
    public final String email;
    /** False for Google accounts, which confirm identity with Google. */
    public final boolean hasPassword;

    public AccountUser(String uid, String name, String email, boolean hasPassword) {
        this.uid = uid;
        this.name = name;
        this.email = email;
        this.hasPassword = hasPassword;
    }
}
