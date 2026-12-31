package com.example.lsmovil.account;

import com.example.lsmovil.R;

/** Problems that a person can understand and act on. */
public enum AccountError {
    CREDENTIALS(R.string.error_credentials),
    EMAIL_USED(R.string.error_email_used),
    WEAK_PASSWORD(R.string.error_weak_password),
    NETWORK(R.string.error_network),
    TOO_MANY(R.string.error_too_many),
    GOOGLE(R.string.error_google),
    NEWER_BACKUP(R.string.error_newer_backup),
    /** The person closed a dialog. There is nothing to show. */
    CANCELLED(0),
    UNKNOWN(R.string.error_unknown);

    public final int message;

    AccountError(int message) {
        this.message = message;
    }
}
