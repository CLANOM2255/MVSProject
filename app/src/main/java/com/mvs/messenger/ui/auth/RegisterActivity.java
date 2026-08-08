package com.mvs.messenger.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.mvs.messenger.R;
import com.mvs.messenger.databinding.ActivityRegisterBinding;
import com.mvs.messenger.ui.chats.ChatListActivity;

public class RegisterActivity extends AppCompatActivity {

    private ActivityRegisterBinding binding;
    private AuthViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        observeViewModel();

        binding.registerButton.setOnClickListener(v -> submit());

        binding.goToLogin.setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }

    private void observeViewModel() {
        viewModel.getLoading().observe(this, isLoading -> {
            binding.progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
            binding.registerButton.setEnabled(!isLoading);
        });

        viewModel.getError().observe(this, message -> {
            if (message != null) {
                binding.usernameLayout.setError(message);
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
        String displayName = text(binding.displayNameInput.getText());
        String password = text(binding.passwordInput.getText());
        String repeat = text(binding.passwordRepeatInput.getText());

        binding.usernameLayout.setError(null);
        binding.displayNameLayout.setError(null);
        binding.passwordLayout.setError(null);
        binding.passwordRepeatLayout.setError(null);

        if (username.length() < 3) {
            binding.usernameLayout.setError(getString(R.string.error_username_short));
            return;
        }
        if (!username.matches("^[a-zA-Z0-9_]+$")) {
            binding.usernameLayout.setError(getString(R.string.error_username_chars));
            return;
        }
        if (displayName.isEmpty()) {
            binding.displayNameLayout.setError(getString(R.string.error_name_empty));
            return;
        }
        if (password.length() < 6) {
            binding.passwordLayout.setError(getString(R.string.error_password_short));
            return;
        }
        if (!password.equals(repeat)) {
            binding.passwordRepeatLayout.setError(getString(R.string.error_password_mismatch));
            return;
        }

        viewModel.register(username, displayName, password);
    }

    private String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
