package com.mvs.messenger.ui.chats;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mvs.messenger.R;
import com.mvs.messenger.data.model.UserDto;
import com.mvs.messenger.databinding.ItemContactBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ContactAdapter extends RecyclerView.Adapter<ContactAdapter.ContactViewHolder> {

    public interface OnContactClick {
        void onClick(UserDto user);
    }

    private final List<UserDto> items = new ArrayList<>();
    private final Map<Long, Long> unread = new HashMap<>();
    private final OnContactClick listener;

    public ContactAdapter(OnContactClick listener) {
        this.listener = listener;
    }

    public void submit(List<UserDto> users) {
        items.clear();
        items.addAll(users);
        notifyDataSetChanged();
    }

    public void setUnreadCounts(Map<Long, Long> counts) {
        unread.clear();
        unread.putAll(counts);
        notifyDataSetChanged();
    }

    /** Bumps one counter without a round trip, so a badge appears instantly. */
    public void incrementUnread(long peerId) {
        unread.merge(peerId, 1L, Long::sum);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getId() != null && items.get(i).getId() == peerId) {
                notifyItemChanged(i);
                return;
            }
        }
    }

    public void clearUnread(long peerId) {
        if (unread.remove(peerId) == null) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getId() != null && items.get(i).getId() == peerId) {
                notifyItemChanged(i);
                return;
            }
        }
    }

    @NonNull
    @Override
    public ContactViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ContactViewHolder(ItemContactBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ContactViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class ContactViewHolder extends RecyclerView.ViewHolder {

        private final ItemContactBinding binding;

        ContactViewHolder(ItemContactBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(UserDto user) {
            String name = user.getDisplayName() == null ? "?" : user.getDisplayName();

            binding.avatarText.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
            binding.nameText.setText(name);

            // Key presence is shown explicitly: without it no conversation is possible
            boolean hasKey = user.hasPublicKey();
            binding.statusText.setText(hasKey ? R.string.contact_has_key : R.string.contact_no_key);
            binding.statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    hasKey ? R.drawable.ic_lock : 0, 0, 0, 0);

            Long count = user.getId() == null ? null : unread.get(user.getId());
            if (count != null && count > 0) {
                binding.unreadBadge.setVisibility(View.VISIBLE);
                binding.unreadBadge.setText(count > 99 ? "99+" : String.valueOf(count));
            } else {
                binding.unreadBadge.setVisibility(View.GONE);
            }

            binding.getRoot().setOnClickListener(v -> listener.onClick(user));
        }
    }
}
