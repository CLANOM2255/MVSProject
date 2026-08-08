package com.mvs.messenger.data.remote;

import com.mvs.messenger.data.model.AuthResponse;
import com.mvs.messenger.data.model.LoginRequest;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.PublicKeyRequest;
import com.mvs.messenger.data.model.RegisterRequest;
import com.mvs.messenger.data.model.UnreadCount;
import com.mvs.messenger.data.model.UserDto;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface ApiService {

    @POST("api/auth/register")
    Call<AuthResponse> register(@Body RegisterRequest request);

    @POST("api/auth/login")
    Call<AuthResponse> login(@Body LoginRequest request);

    @GET("api/users")
    Call<List<UserDto>> getContacts();

    @GET("api/users/{id}/public-key")
    Call<UserDto> getPublicKey(@Path("id") long userId);

    @POST("api/users/me/public-key")
    Call<UserDto> uploadPublicKey(@Body PublicKeyRequest request);

    /** Conversation history with one peer, still encrypted. */
    @GET("api/messages/{peerId}")
    Call<List<MessageDto>> getHistory(@Path("peerId") long peerId);

    /** Unread totals per sender, for the contact list badges. */
    @GET("api/messages/unread")
    Call<List<UnreadCount>> getUnreadCounts();

    /** Marks a conversation as read. Called when the chat screen opens. */
    @POST("api/messages/{peerId}/read")
    Call<Void> markConversationRead(@Path("peerId") long peerId);
}
