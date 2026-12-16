package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputFilter;
import android.text.InputType;
import android.util.AtomicFile;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.ClientSecretEnvelope;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.security.KeyStore;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Only the login page requests the API hash. No BuildConfig constant or APK resource carries it. */
final class PersonalLogin {
    private static final String ALIAS = "personal.login.v1";
    private static final String PROVIDER = "AndroidKeyStore";
    private final BaseFragment host;
    private boolean busy, closed;
    private String value;

    PersonalLogin(BaseFragment host) {
        this.host = host;
    }

    String value() {
        return BuildConfig.PERSONAL_BUILD ? value : BuildVars.APP_HASH;
    }

    void close() {
        closed = true;
        value = null;
    }

    void forget() {
        value = null;
        Utilities.globalQueue.postRunnable(() -> file().delete());
    }

    private static AtomicFile file() {
        return new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "personal-login.v1"));
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore keys = KeyStore.getInstance(PROVIDER);
        keys.load(null);
        if (keys.containsAlias(ALIAS)) return (SecretKey) keys.getKey(ALIAS, null);
        if (!create) return null;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private static String read() {
        try {
            SecretKey secret = key(false);
            return secret == null ? null : ClientSecretEnvelope.open(file().readFully(), secret, BuildVars.APP_ID);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean write(String input) {
        AtomicFile storage = file();
        FileOutputStream stream = null;
        try {
            byte[] record = ClientSecretEnvelope.seal(input, key(true), BuildVars.APP_ID);
            stream = storage.startWrite();
            stream.write(record);
            storage.finishWrite(stream);
            return input.equals(read());
        } catch (Exception e) {
            if (stream != null) storage.failWrite(stream);
            return false;
        }
    }

    private boolean active() {
        Activity activity = host.getParentActivity();
        return !closed && !host.isFinished && !host.isPaused() && activity != null
                && !activity.isFinishing() && !activity.isDestroyed();
    }

    void prepare(boolean ask, Runnable ready) {
        if (closed || busy) return;
        if (value() != null) {
            ready.run();
            return;
        }
        busy = true;
        Utilities.globalQueue.postRunnable(() -> {
            String stored = read();
            AndroidUtilities.runOnUIThread(() -> {
                busy = false;
                if (!active()) return;
                value = stored;
                if (stored != null) ready.run();
                else if (ask) prompt(ready);
            });
        });
    }

    private void prompt(Runnable ready) {
        Activity context = host.getParentActivity();
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setHint("API hash");
        input.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(host.getThemedColor(Theme.key_dialogTextGray2));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        input.setSaveEnabled(false);
        input.setFilterTouchesWhenObscured(true);
        if (Build.VERSION.SDK_INT >= 26) {
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        }
        if (Build.VERSION.SDK_INT >= 29) input.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        LinearLayout content = new LinearLayout(context);
        content.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 54, 20, 0, 20, 0));
        AlertDialog dialog = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModLocalLogin))
                .setMessage(getString(R.string.ModLocalLoginInfo)).setView(content)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Continue), null).create();
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        busy = true;
        if (host.showDialog(dialog, true, ignored -> {
            busy = false;
            input.getText().clear();
        }) == null) {
            busy = false;
            return;
        }
        View confirm = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        confirm.setFilterTouchesWhenObscured(true);
        confirm.setOnClickListener(button -> {
            if (!ClientSecretEnvelope.valid(input.getText())) {
                input.setError(getString(R.string.ModLocalLoginInvalid));
                return;
            }
            String entered = input.getText().toString();
            input.getText().clear();
            confirm.setEnabled(false);
            input.setEnabled(false);
            Utilities.globalQueue.postRunnable(() -> {
                boolean ok = write(entered);
                AndroidUtilities.runOnUIThread(() -> {
                    if (!active() || !dialog.isShowing()) return;
                    if (!ok) {
                        confirm.setEnabled(true);
                        input.setEnabled(true);
                        Toast.makeText(context, getString(R.string.ModLocalLoginError), Toast.LENGTH_LONG).show();
                        return;
                    }
                    value = entered;
                    busy = false;
                    dialog.dismiss();
                    ready.run();
                });
            });
        });
        input.requestFocus();
        AndroidUtilities.showKeyboard(input);
    }
}
