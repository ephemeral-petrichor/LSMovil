package com.example.lsmovil.account;

import android.util.Log;

import com.example.lsmovil.data.ProgressJson;
import com.example.lsmovil.data.ProgressRepository;
import com.example.lsmovil.domain.LearnerState;

import org.json.JSONException;

/** Joins the progress of this phone with the online backup. Merging never loses practice. */
public final class Backup {
    private final AccountGateway account;
    private final ProgressRepository progress;
    private boolean running;
    private long lastSynced = -1;

    public Backup(AccountGateway account, ProgressRepository progress) {
        this.account = account;
        this.progress = progress;
    }

    public void sync(Callback<Void> done) {
        AccountUser user = account.user();
        if (user == null) {
            done.onError(AccountError.UNKNOWN);
            return;
        }
        progress.useOwner(user.uid);
        account.readBackup(new Callback<String>() {
            @Override
            public void onSuccess(String json) {
                AccountUser now = account.user();
                if (now == null || !now.uid.equals(user.uid)) {
                    done.onError(AccountError.CANCELLED);
                    return;
                }
                if (json != null) {
                    LearnerState remote;
                    try {
                        remote = ProgressJson.read(json);
                    } catch (JSONException e) {
                        // Never overwrite a backup that this version cannot understand.
                        Log.w("Backup", "Backup could not be read", e);
                        done.onError(AccountError.NEWER_BACKUP);
                        return;
                    }
                    progress.merge(remote);
                }
                long version = progress.get().updatedAt;
                account.writeBackup(ProgressJson.write(progress.get()), new Callback<Void>() {
                    @Override
                    public void onSuccess(Void value) {
                        lastSynced = version;
                        done.onSuccess(null);
                    }

                    @Override
                    public void onError(AccountError error) {
                        done.onError(error);
                    }
                });
            }

            @Override
            public void onError(AccountError error) {
                done.onError(error);
            }
        });
    }

    /** Best effort when the app goes to the background. The next one tries again. */
    public void syncQuietly() {
        if (running || account.user() == null || progress.get().updatedAt == lastSynced) {
            return;
        }
        running = true;
        sync(new Callback<Void>() {
            @Override
            public void onSuccess(Void value) {
                running = false;
            }

            @Override
            public void onError(AccountError error) {
                running = false;
            }
        });
    }
}
