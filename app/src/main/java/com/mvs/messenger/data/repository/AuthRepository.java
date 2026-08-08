package com.mvs.messenger.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.mvs.messenger.BuildConfig;
import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.data.model.AuthResponse;
import com.mvs.messenger.data.model.ErrorResponse;
import com.mvs.messenger.data.model.LoginRequest;
import com.mvs.messenger.data.model.PublicKeyRequest;
import com.mvs.messenger.data.model.RegisterRequest;
import com.mvs.messenger.data.model.UserDto;
import com.mvs.messenger.data.remote.ApiClient;
import com.mvs.messenger.data.remote.ApiService;
import com.mvs.messenger.util.ApiResult;
import com.mvs.messenger.util.ResultCallback;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Data access for authentication.
 * ViewModels know about this class only, never about Retrofit or preferences.
 */
public class AuthRepository {

    private static final String TAG = "MVS-Auth";

    private final ApiService api;
    private final SessionManager session;

    public AuthRepository(Context context) {
        this.api = ApiClient.getApi(context);
        this.session = SessionManager.getInstance(context);
    }

    public void register(String username, String displayName, String password,
                         String publicKey, ResultCallback<AuthResponse> callback) {
        enqueueAuth(api.register(new RegisterRequest(username, displayName, password, publicKey)), callback);
    }

    public void login(String username, String password, ResultCallback<AuthResponse> callback) {
        enqueueAuth(api.login(new LoginRequest(username, password)), callback);
    }

    public void logout() {
        session.clear();
    }

    /**
     * Publishes this device's public key.
     *
     * Needed after a reinstall or a login on a new device: the private key is
     * device-bound, so the server must learn the matching public half or peers
     * would encrypt to a key nobody can undo.
     */
    public void uploadPublicKey(String publicKey, ResultCallback<Boolean> callback) {
        api.uploadPublicKey(new PublicKeyRequest(publicKey)).enqueue(new Callback<UserDto>() {
            @Override
            public void onResponse(@NonNull Call<UserDto> call, @NonNull Response<UserDto> response) {
                callback.onResult(response.isSuccessful()
                        ? ApiResult.success(true)
                        : ApiResult.error("Could not publish the public key"));
            }

            @Override
            public void onFailure(@NonNull Call<UserDto> call, @NonNull Throwable t) {
                Log.e(TAG, "Publishing the public key failed", t);
                callback.onResult(ApiResult.error(networkMessage(t)));
            }
        });
    }

    private void enqueueAuth(Call<AuthResponse> call, ResultCallback<AuthResponse> callback) {
        call.enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    AuthResponse body = response.body();

                    session.saveSession(
                            body.getToken(),
                            body.getUser().getId(),
                            body.getUser().getUsername(),
                            body.getUser().getDisplayName()
                    );

                    callback.onResult(ApiResult.success(body));
                } else {
                    callback.onResult(ApiResult.error(parseError(response)));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                Log.e(TAG, "Request to " + call.request().url() + " never reached the server", t);
                callback.onResult(ApiResult.error(networkMessage(t)));
            }
        });
    }

    /** Reads {"message": "..."} out of an error body so the server's wording is shown. */
    private String parseError(Response<?> response) {
        try {
            if (response.errorBody() != null) {
                ErrorResponse error = new Gson().fromJson(response.errorBody().string(), ErrorResponse.class);
                if (error != null && error.getMessage() != null) {
                    return error.getMessage();
                }
            }
        } catch (Exception ignored) {
            // never fail while reporting a failure
        }
        return "Request failed with code " + response.code();
    }

    /** In debug builds the exception class is surfaced — it saves diagnosis time. */
    private String networkMessage(Throwable t) {
        if (BuildConfig.DEBUG) {
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        return "Cannot reach the server. Make sure it is running.";
    }
}
