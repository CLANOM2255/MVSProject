package com.mvs.messenger.ui.auth;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.mvs.messenger.crypto.CryptoManager;
import com.mvs.messenger.data.model.AuthResponse;
import com.mvs.messenger.data.repository.AuthRepository;

/**
 * Drives the login and sign-up screens.
 *
 * This is also where the key pair is born: it is generated on the device before
 * the sign-up request is sent, and only the public half travels with the form.
 * The private half never leaves.
 */
public class AuthViewModel extends AndroidViewModel {

    private static final String TAG = "MVS-Auth";

    private final AuthRepository repository;
    private final CryptoManager crypto;

    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<AuthResponse> success = new MutableLiveData<>();

    public AuthViewModel(@NonNull Application application) {
        super(application);
        this.repository = new AuthRepository(application);
        this.crypto = CryptoManager.getInstance(application);
    }

    public LiveData<Boolean> getLoading() { return loading; }
    public LiveData<String> getError() { return error; }
    public LiveData<AuthResponse> getSuccess() { return success; }

    public void register(String username, String displayName, String password) {
        loading.setValue(true);

        String publicKey;
        try {
            // Generated in memory only. It is written to disk after the server
            // accepts the sign-up, so a failed attempt leaves no orphaned key.
            publicKey = crypto.prepareKeyPairForRegistration();
        } catch (Exception e) {
            Log.e(TAG, "Key pair generation failed", e);
            loading.setValue(false);
            error.setValue("Could not prepare encryption keys");
            return;
        }

        repository.register(username, displayName, password, publicKey, result -> {
            loading.postValue(false);
            if (result.isSuccess()) {
                crypto.commitPendingKeyPair(result.getData().getUser().getId());
                success.postValue(result.getData());
            } else {
                error.postValue(result.getErrorMessage());
            }
        });
    }

    public void login(String username, String password) {
        loading.setValue(true);

        repository.login(username, password, result -> {
            if (!result.isSuccess()) {
                loading.postValue(false);
                error.postValue(result.getErrorMessage());
                return;
            }
            syncPublicKey(result.getData());
        });
    }

    /**
     * Reconciles the key on the server with the one on this device.
     *
     * Keys are stored per account and survive logout, so signing back in on the
     * same device reuses the existing pair and old conversations stay readable.
     * A genuinely new device has no pair yet, generates one, and publishes it —
     * at the cost of not being able to read history encrypted for the old key.
     * That cost is unavoidable when a private key is never copied anywhere.
     */
    private void syncPublicKey(AuthResponse response) {
        long userId = response.getUser().getId() == null ? -1 : response.getUser().getId();

        String localPublicKey;
        try {
            localPublicKey = crypto.ensureKeyPair(userId);
        } catch (Exception e) {
            Log.e(TAG, "Could not access the key pair", e);
            loading.postValue(false);
            error.postValue("Could not prepare encryption keys");
            return;
        }

        if (localPublicKey.equals(response.getUser().getPublicKey())) {
            loading.postValue(false);
            success.postValue(response);
            return;
        }

        Log.i(TAG, "Server key differs from the local one, publishing ours");
        repository.uploadPublicKey(localPublicKey, uploadResult -> {
            loading.postValue(false);
            if (uploadResult.isSuccess()) {
                success.postValue(response);
            } else {
                error.postValue(uploadResult.getErrorMessage());
            }
        });
    }

    public void consumeError() {
        error.setValue(null);
    }
}
