package com.mvs.messenger.data.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.mvs.messenger.BuildConfig;
import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.MessageType;
import com.mvs.messenger.data.model.OutgoingMessage;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * WebSocket client built directly on OkHttp.
 *
 * Why not a STOMP library: the only widely used Android implementation has been
 * unmaintained for years and drags in RxJava. This reuses the OkHttp instance
 * already required for REST, adds no dependency and keeps the protocol explicit.
 *
 * Authentication rides in the Authorization header of the handshake request.
 * Passing the token as a query parameter would leave it in proxy and server logs.
 */
public class ChatWebSocketClient {

    private static final String TAG = "MVS-WS";
    private static final int NORMAL_CLOSURE = 1000;

    /** Backoff schedule so a dead server is not hammered. */
    private static final long[] RETRY_DELAYS_MS = {1_000, 2_000, 5_000, 10_000};

    public interface Listener {
        void onMessage(MessageDto message);
        void onConnectionChanged(boolean connected);
    }

    private final OkHttpClient client;
    private final SessionManager session;
    private final Gson gson = new Gson();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable private WebSocket webSocket;
    @Nullable private Listener listener;

    private boolean shouldReconnect = true;
    private int retryAttempt = 0;

    public ChatWebSocketClient(Context context) {
        this.session = SessionManager.getInstance(context);
        this.client = new OkHttpClient.Builder()
                // Keeps the connection alive through NAT and surfaces a drop quickly
                .pingInterval(20, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                // Images travel as one large frame, so writes need room to breathe
                .writeTimeout(60, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void connect() {
        shouldReconnect = true;

        String token = session.getToken();
        if (token == null) {
            Log.w(TAG, "No token, connection aborted");
            return;
        }

        Request request = new Request.Builder()
                .url(BuildConfig.WS_URL)
                .header("Authorization", "Bearer " + token)
                .build();

        Log.d(TAG, "Connecting to " + BuildConfig.WS_URL);
        webSocket = client.newWebSocket(request, new SocketListener());
    }

    public void disconnect() {
        shouldReconnect = false;
        if (webSocket != null) {
            webSocket.close(NORMAL_CLOSURE, "Screen closed");
            webSocket = null;
        }
    }

    /** Returns false when the socket is down and the frame was not queued. */
    public boolean send(Long recipientId, String ciphertext, String iv, MessageType type) {
        if (webSocket == null) {
            return false;
        }
        return webSocket.send(gson.toJson(new OutgoingMessage(recipientId, ciphertext, iv, type)));
    }

    private void scheduleReconnect() {
        if (!shouldReconnect) {
            return;
        }
        long delay = RETRY_DELAYS_MS[Math.min(retryAttempt, RETRY_DELAYS_MS.length - 1)];
        retryAttempt++;
        Log.d(TAG, "Reconnecting in " + delay + " ms (attempt " + retryAttempt + ")");
        mainHandler.postDelayed(this::connect, delay);
    }

    private void notifyConnection(boolean connected) {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onConnectionChanged(connected);
            }
        });
    }

    private class SocketListener extends WebSocketListener {

        @Override
        public void onOpen(@NonNull WebSocket ws, @NonNull Response response) {
            Log.i(TAG, "Connected");
            retryAttempt = 0;
            notifyConnection(true);
        }

        @Override
        public void onMessage(@NonNull WebSocket ws, @NonNull String text) {
            try {
                MessageDto dto = gson.fromJson(text, MessageDto.class);
                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onMessage(dto);
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "Malformed inbound frame", e);
            }
        }

        @Override
        public void onClosing(@NonNull WebSocket ws, int code, @NonNull String reason) {
            Log.i(TAG, "Closing: " + code + " " + reason);
            ws.close(NORMAL_CLOSURE, null);
            notifyConnection(false);
        }

        @Override
        public void onFailure(@NonNull WebSocket ws, @NonNull Throwable t, @Nullable Response response) {
            Log.e(TAG, "Connection failed", t);
            notifyConnection(false);
            scheduleReconnect();
        }
    }
}
