package com.example.cafftrak;

// SipEventAdapter.java
// RecyclerView adapter for the sip event log in HistoryFragment.
// Displays SipEvent objects from Room database
// Takes SipEvent objects and renders them as visible row

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SipEventAdapter extends RecyclerView.Adapter<SipEventAdapter.SipViewHolder> {

    private List<SipEvent> events; // Holds a list of SipEvent objects from the database

    public SipEventAdapter(List<SipEvent> events) {
        this.events = events;
    }

    @NonNull
    @Override
    public SipViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_drink_log, parent, false);
        return new SipViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SipViewHolder holder, int position) {
        SipEvent event = events.get(position);

        // Profile icon based on profile name
        String icon = getIconForProfile(event.getProfileName());
        holder.tvDrinkIcon.setText(icon);
        holder.tvDrinkType.setText(event.getProfileName());
        holder.tvDrinkCaffeine.setText(String.format(Locale.US, "%.0fmg", event.getCaffeineMg()));

        SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.US);
        holder.tvDrinkTime.setText(sdf.format(new Date(event.getTimestamp())).toLowerCase());
    }

    @Override
    public int getItemCount() {
        return events.size();
    }

    public void updateEvents(List<SipEvent> newEvents) {
        this.events = newEvents;
        notifyDataSetChanged();
    }

    // Map profile names to emoji icons
    private String getIconForProfile(String profileName) {
        if (profileName == null) return "🧋";
        switch (profileName.toLowerCase()) {
            case "water": return "💧";
            case "coffee": return "☕";
            case "tea": return "🍵";
            case "soda": return "🥤";
            case "energy": return "⚡";
            default: return "🧋";
        }
    }

    static class SipViewHolder extends RecyclerView.ViewHolder {
        TextView tvDrinkIcon;
        TextView tvDrinkType;
        TextView tvDrinkCaffeine;
        TextView tvDrinkTime;

        SipViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDrinkIcon = itemView.findViewById(R.id.tv_drink_icon);
            tvDrinkType = itemView.findViewById(R.id.tv_drink_type);
            tvDrinkCaffeine = itemView.findViewById(R.id.tv_drink_caffeine);
            tvDrinkTime = itemView.findViewById(R.id.tv_drink_time);
        }
    }
}
