package com.example.lsmovil.ui.account;

import android.os.Bundle;
import android.util.Patterns;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.account.AccountError;
import com.example.lsmovil.account.AccountGateway;
import com.example.lsmovil.account.AccountUser;
import com.example.lsmovil.account.Callback;
import com.example.lsmovil.databinding.ActivityAccountBinding;
import com.example.lsmovil.databinding.DialogPasswordBinding;
import com.example.lsmovil.ui.Ui;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import androidx.core.util.Consumer;

/** Sign in, sign up and account management in one screen. */
public class AccountActivity extends AppCompatActivity {
    private static final String STATE_NEW = "new";
    private static final int MIN_PASSWORD = 8;

    private ActivityAccountBinding ui;
    private LsmApp app;
    private AccountGateway account;
    private boolean creating;

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        account = app.account();
        creating = state != null && state.getBoolean(STATE_NEW);
        ui = ActivityAccountBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.unavailable.image.setImageResource(R.drawable.mascota_descansa);
        ui.unavailable.title.setText(R.string.account_unavailable);
        ui.unavailable.detail.setText(R.string.account_unavailable_detail);
        ui.submit.setOnClickListener(v -> submit());
        ui.google.setOnClickListener(v -> {
            busy(true);
            account.signInWithGoogle(this, signedIn());
        });
        ui.forgot.setOnClickListener(v -> sendReset());
        ui.toggle.setOnClickListener(v -> {
            creating = !creating;
            show();
        });
        ui.sync.setOnClickListener(v -> sync());
        ui.signOut.setOnClickListener(v -> signOut());
        ui.delete.setOnClickListener(v -> confirmDelete());
        show();
    }

    private void show() {
        AccountUser user = account.user();
        ui.unavailable.getRoot().setVisibility(account.available() ? View.GONE : View.VISIBLE);
        ui.scroll.setVisibility(account.available() ? View.VISIBLE : View.GONE);
        ui.form.setVisibility(user == null ? View.VISIBLE : View.GONE);
        ui.session.setVisibility(user == null ? View.GONE : View.VISIBLE);
        if (user != null) {
            boolean named = user.name != null && !user.name.isEmpty();
            ui.userName.setText(named ? user.name : user.email);
            ui.userEmail.setText(user.email);
            ui.userEmail.setVisibility(named ? View.VISIBLE : View.GONE);
            return;
        }
        ui.nameBox.setVisibility(creating ? View.VISIBLE : View.GONE);
        ui.passwordBox.setHelperText(creating ? getString(R.string.account_password_help) : null);
        ui.submit.setText(creating ? R.string.account_sign_up : R.string.account_sign_in);
        ui.toggle.setText(creating ? R.string.account_to_sign_in : R.string.account_to_sign_up);
        ui.forgot.setVisibility(creating ? View.GONE : View.VISIBLE);
        ui.google.setVisibility(account.googleAvailable() ? View.VISIBLE : View.GONE);
        for (TextInputLayout box : new TextInputLayout[]{ui.nameBox, ui.emailBox, ui.passwordBox}) {
            box.setError(null);
        }
    }

    private static String text(TextInputEditText field) {
        return String.valueOf(field.getText()).trim();
    }

    private boolean check(TextInputLayout box, boolean ok, int error) {
        box.setError(ok ? null : getString(error));
        return ok;
    }

    private boolean checkEmail() {
        return check(ui.emailBox, Patterns.EMAIL_ADDRESS.matcher(text(ui.email)).matches(), R.string.error_email);
    }

    private void submit() {
        // A password may start or end with a space, so it is not trimmed.
        String password = String.valueOf(ui.password.getText());
        boolean ok = !creating || check(ui.nameBox, !text(ui.name).isEmpty(), R.string.error_name);
        ok &= checkEmail();
        ok &= creating ? check(ui.passwordBox, password.length() >= MIN_PASSWORD, R.string.error_password)
                : check(ui.passwordBox, !password.isEmpty(), R.string.error_password_empty);
        if (!ok) {
            return;
        }
        busy(true);
        if (creating) {
            account.signUp(text(ui.name), text(ui.email), password, signedIn());
        } else {
            account.signIn(text(ui.email), password, signedIn());
        }
    }

    private Callback<AccountUser> signedIn() {
        return callback(user -> {
            ui.password.setText(null);
            show();
            sync();
        });
    }

    private void sendReset() {
        if (!checkEmail()) {
            ui.email.requestFocus();
            return;
        }
        busy(true);
        account.sendPasswordReset(text(ui.email), callback(x -> say(R.string.account_reset_sent)));
    }

    private void sync() {
        busy(true);
        app.backup().sync(callback(x -> say(R.string.account_synced)));
    }

    private void signOut() {
        account.signOut();
        show();
        say(R.string.account_signed_out);
    }

    private void confirmDelete() {
        AccountUser user = account.user();
        if (user == null) {
            show();
            return;
        }
        DialogPasswordBinding form = DialogPasswordBinding.inflate(getLayoutInflater());
        String message = getString(R.string.account_delete_message);
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.account_delete_title)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.account_delete, (d, w) ->
                        delete(String.valueOf(form.password.getText()), user.hasPassword));
        if (user.hasPassword) {
            message += "\n\n" + getString(R.string.account_delete_password);
            dialog.setView(form.getRoot());
        }
        dialog.setMessage(message).show();
    }

    private void delete(String password, boolean needed) {
        if (needed && password.isEmpty()) {
            say(R.string.error_password_empty);
            return;
        }
        busy(true);
        account.deleteAccount(this, password, callback(x -> {
            app.progress().forgetOwner();
            show();
            say(R.string.account_deleted);
        }));
    }

    /** Wraps a result so that a closed screen is never touched. */
    private <T> Callback<T> callback(Consumer<T> onSuccess) {
        return new Callback<T>() {
            @Override
            public void onSuccess(T value) {
                if (!isDestroyed()) {
                    busy(false);
                    onSuccess.accept(value);
                }
            }

            @Override
            public void onError(AccountError error) {
                if (!isDestroyed()) {
                    busy(false);
                    if (error.message != 0) {
                        say(error.message);
                    }
                }
            }
        };
    }

    private void busy(boolean on) {
        ui.busy.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        for (View v : new View[]{ui.submit, ui.google, ui.forgot, ui.toggle, ui.sync, ui.signOut, ui.delete}) {
            v.setEnabled(!on);
        }
    }

    private void say(int message) {
        Snackbar.make(ui.getRoot(), message, Snackbar.LENGTH_LONG).show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_NEW, creating);
    }
}
