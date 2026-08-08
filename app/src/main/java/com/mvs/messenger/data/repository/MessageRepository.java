package com.mvs.messenger.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.UnreadCount;
import com.mvs.messenger.data.remote.ApiClient;
import com.mvs.messenger.data.remote.ApiService;
import com.mvs.messenger.util.ApiResult;
import com.mvs.messenger.util.ResultCallback;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MessageRepository {

    private static final String TAG = "MVS-Messages";

    private final ApiService api;

    public MessageRepository(Context context) {
        this.api = ApiClient.getApi(context);
    }

    /** Unread totals per sender. Drives the badges in the contact list. */
    public void loadUnreadCounts(ResultCallback<List<UnreadCount>> callback) {
        api.getUnreadCounts().enqueue(new Callback<List<UnreadCount>>() {
            @Override
            public void onResponse(@NonNull Call<List<UnreadCount>> call,
                                   @NonNull Response<List<UnreadCount>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onResult(ApiResult.success(response.body()));
                } else {
                    callback.onResult(ApiResult.error("Could not load unread counts"));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<UnreadCount>> call, @NonNull Throwable t) {
                Log.e(TAG, "Loading unread counts failed", t);
                callback.onResult(ApiResult.error("Cannot reach the server"));
            }
        });
    }

    /**
     * Marks a conversation as read. Fire and forget: a failure here only means
     * a badge stays visible slightly longer, which is not worth interrupting
     * the user over.
     */
    public void markConversationRead(long peerId) {
        api.markConversationRead(peerId).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                // nothing to do
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                Log.w(TAG, "Could not mark conversation as read", t);
            }
        });
    }

    public void loadHistory(long peerId, ResultCallback<List<MessageDto>> callback) {
        api.getHistory(peerId).enqueue(new Callback<List<MessageDto>>() {
            @Override
            public void onResponse(@NonNull Call<List<MessageDto>> call,
                                   @NonNull Response<List<MessageDto>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onResult(ApiResult.success(response.body()));
                } else {
                    callback.onResult(ApiResult.error("Could not load history (" + response.code() + ")"));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<MessageDto>> call, @NonNull Throwable t) {
                Log.e(TAG, "Loading history failed", t);
                callback.onResult(ApiResult.error("Cannot reach the server"));
            }
        });
    }
}
