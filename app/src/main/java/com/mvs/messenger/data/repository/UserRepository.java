package com.mvs.messenger.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.mvs.messenger.data.model.UserDto;
import com.mvs.messenger.data.remote.ApiClient;
import com.mvs.messenger.data.remote.ApiService;
import com.mvs.messenger.util.ApiResult;
import com.mvs.messenger.util.ResultCallback;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class UserRepository {

    private static final String TAG = "MVS-Users";

    private final ApiService api;

    public UserRepository(Context context) {
        this.api = ApiClient.getApi(context);
    }

    /** A peer's public key, required to derive the shared secret via ECDH. */
    public void loadPublicKey(long peerId, ResultCallback<UserDto> callback) {
        api.getPublicKey(peerId).enqueue(new Callback<UserDto>() {
            @Override
            public void onResponse(@NonNull Call<UserDto> call, @NonNull Response<UserDto> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onResult(ApiResult.success(response.body()));
                } else {
                    callback.onResult(ApiResult.error("Could not fetch the contact's key"));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserDto> call, @NonNull Throwable t) {
                Log.e(TAG, "Fetching the peer key failed", t);
                callback.onResult(ApiResult.error("Cannot reach the server"));
            }
        });
    }

    public void loadContacts(ResultCallback<List<UserDto>> callback) {
        api.getContacts().enqueue(new Callback<List<UserDto>>() {
            @Override
            public void onResponse(@NonNull Call<List<UserDto>> call,
                                   @NonNull Response<List<UserDto>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onResult(ApiResult.success(response.body()));
                } else if (response.code() == 401) {
                    callback.onResult(ApiResult.error("Session expired, please log in again"));
                } else {
                    callback.onResult(ApiResult.error("Could not load contacts"));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<UserDto>> call, @NonNull Throwable t) {
                Log.e(TAG, "Loading contacts failed", t);
                callback.onResult(ApiResult.error("Cannot reach the server"));
            }
        });
    }
}
