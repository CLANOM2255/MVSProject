package com.mvs.messenger.ui.auth;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.databinding.ActivityWelcomeBinding;
import com.mvs.messenger.ui.chats.ChatListActivity;

/**
 * Entry point. Skips straight into the app when a session is already stored.
 */
public class WelcomeActivity extends AppCompatActivity {

    private ActivityWelcomeBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (SessionManager.getInstance(this).isLoggedIn()) {
            startActivity(new Intent(this, ChatListActivity.class));
            finish();
            return;
        }

        binding = ActivityWelcomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.registerButton.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        binding.loginButton.setOnClickListener(v ->
                startActivity(new Intent(this, LoginActivity.class)));
    }
}
