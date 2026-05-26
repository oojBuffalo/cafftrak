package com.example.cafftrak;

// DrinkLogAdapter.java
// RecyclerView adapter for displaying drink log entries in the History fragment.
// Each row shows the drink icon, type, caffeine amount, and time logged.
// Used to determine how each history log row should look like.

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

public class DrinkLogAdapter extends RecyclerView.Adapter<DrinkLogAdapter.DrinkViewHolder> {

    private List<DrinkEntry> drinks;

    // Saves the history drink list so the adapter can use it later
    public DrinkLogAdapter(List<DrinkEntry> drinks) {
        this.drinks = drinks;
    }

    // Takes the xml file and turn it into the actual View object
    // Builds an empty row from the XML template
    // Called when the RecyclerView needs a new row
    @NonNull
    @Override
    public DrinkViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_drink_log, parent, false);
        return new DrinkViewHolder(view);
    }

    // Display data
    // What to show in each row (Icon, type, caffeine, time)
    @Override
    public void onBindViewHolder(@NonNull DrinkViewHolder holder, int position) {
        DrinkEntry drink = drinks.get(position);

        holder.tvDrinkIcon.setText(drink.getIcon());
        holder.tvDrinkType.setText(drink.getType());
        holder.tvDrinkCaffeine.setText(String.format(Locale.US, "%.0fmg", drink.getCaffeineMg()));

        SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.US);
        holder.tvDrinkTime.setText(sdf.format(new Date(drink.getTimestamp())).toLowerCase());
    }

    // How many total rows or drinks in the list
    @Override
    public int getItemCount() {
        return drinks.size();
    }

    // Update the data when drinks list changes
    public void updateDrinks(List<DrinkEntry> newDrinks) {
        this.drinks = newDrinks;
        notifyDataSetChanged();
    }

    static class DrinkViewHolder extends RecyclerView.ViewHolder {
        TextView tvDrinkIcon;
        TextView tvDrinkType;
        TextView tvDrinkCaffeine;
        TextView tvDrinkTime;

        DrinkViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDrinkIcon = itemView.findViewById(R.id.tv_drink_icon);
            tvDrinkType = itemView.findViewById(R.id.tv_drink_type);
            tvDrinkCaffeine = itemView.findViewById(R.id.tv_drink_caffeine);
            tvDrinkTime = itemView.findViewById(R.id.tv_drink_time);
        }
    }
}
