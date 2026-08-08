package com.mvs.messenger.data.remote;

import android.content.Context;

import com.mvs.messenger.BuildConfig;
import com.mvs.messenger.data.local.SessionManager;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/** Single place where Retrofit is configured. */
public class ApiClient {

    private static ApiService apiService;

    public static synchronized ApiService getApi(Context context) {
        if (apiService == null) {
            SessionManager session = SessionManager.getInstance(context);

            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            // Bodies are logged in debug builds only: passwords must never
            // reach a production log
            logging.setLevel(BuildConfig.DEBUG
                    ? HttpLoggingInterceptor.Level.HEADERS
                    : HttpLoggingInterceptor.Level.NONE);

            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(new AuthInterceptor(session))
                    .addInterceptor(logging)
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .build();

            apiService = new Retrofit.Builder()
                    .baseUrl(BuildConfig.BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(ApiService.class);
        }
        return apiService;
    }
}
