package com.mvs.messenger.data.remote;

import androidx.annotation.NonNull;

import com.mvs.messenger.data.local.SessionManager;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Attaches "Authorization: Bearer <token>" to every request except the auth
 * endpoints themselves, where no token exists yet.
 */
public class AuthInterceptor implements Interceptor {

    private final SessionManager sessionManager;

    public AuthInterceptor(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request original = chain.request();

        if (original.url().encodedPath().contains("/api/auth/")) {
            return chain.proceed(original);
        }

        String token = sessionManager.getToken();
        if (token == null) {
            return chain.proceed(original);
        }

        return chain.proceed(original.newBuilder()
                .header("Authorization", "Bearer " + token)
                .build());
    }
}
