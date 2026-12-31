package com.example.lsmovil.account;

import android.content.Context;

import com.google.firebase.FirebaseApp;

/** Chooses the implementation for this build. */
public final class AccountGateways {
    private AccountGateways() {
    }

    public static AccountGateway create(Context context) {
        // Without google-services.json Firebase does not start and this list is empty.
        return FirebaseApp.getApps(context).isEmpty() ? new NoAccountGateway()
                : new FirebaseAccountGateway(context);
    }
}
