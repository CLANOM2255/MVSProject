package com.mvs.messenger.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.mvs.messenger.R;
import com.mvs.messenger.databinding.ActivityLoginBinding;
import com.mvs.messenger.ui.chats.ChatListActivity;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding binding;
    private AuthViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        observeViewModel();

        binding.loginButton.setOnClickListener(v -> submit());

        binding.goToRegister.setOnClickListener(v -> {
            startActivity(new Intent(this, RegisterActivity.class));
            finish();
        });
    }

    private void observeViewModel() {
        viewModel.getLoading().observe(this, isLoading -> {
            binding.progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
            binding.loginButton.setEnabled(!isLoading);
        });

        viewModel.getError().observe(this, message -> {
            if (message != null) {
                binding.passwordLayout.setError(message);
                viewModel.consumeError();
            }
        });

        viewModel.getSuccess().observe(this, response -> {
            if (response != null) {
                Intent intent = new Intent(this, ChatListActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        });
    }

    private void submit() {
        String username = text(binding.usernameInput.getText());
        String password = text(binding.passwordInput.getText());

        binding.usernameLayout.setError(null);
        binding.passwordLayout.setError(null);

        if (username.length() < 3) {
            binding.usernameLayout.setError(getString(R.string.error_username_short));
            return;
        }
        if (password.length() < 6) {
            binding.passwordLayout.setError(getString(R.string.error_password_short));
            return;
        }

        viewModel.login(username, password);
    }

    private String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
