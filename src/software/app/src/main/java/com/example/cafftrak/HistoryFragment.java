package com.example.cafftrak;

// HistoryFragment.java
// Displays caffeine history: decay chart and sip event log.
// Sprint 1: "Drive History from repository query results."
// Sprint 1 acceptance: "At least 20 sip events persisted and rendered after app restart."
// Sprint 2: "Render events in History screen with timestamp and caffeine contribution."

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class HistoryFragment extends Fragment {

    // ===== UI Elements =====
    private LineChart caffeineChart;
    private RecyclerView rvDrinkLog;
    private TextView tvHistoryTotal;
    private TextView tvHistoryDrinks;
    private TextView tvEmptyState;

    // Adapter for the drink log RecyclerView
    private SipEventAdapter adapter;

    // Decay model (matches Dashboard)
    private double halfLifeMs = 5.0 * 60 * 60 * 1000;
    private double decayConstant = Math.log(2) / halfLifeMs;

    // BLE service reference
    private CaffTrakBleService bleService;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        caffeineChart = view.findViewById(R.id.caffeine_chart);
        rvDrinkLog = view.findViewById(R.id.rv_drink_log);
        tvHistoryTotal = view.findViewById(R.id.tv_history_total);
        tvHistoryDrinks = view.findViewById(R.id.tv_history_drinks);
        tvEmptyState = view.findViewById(R.id.tv_empty_state);

        // Set up RecyclerView with SipEvent adapter
        adapter = new SipEventAdapter(new ArrayList<>());
        rvDrinkLog.setLayoutManager(new LinearLayoutManager(getContext()));
        rvDrinkLog.setAdapter(adapter);

        setupChart();

        // If service is already bound, observe immediately
        if (getActivity() instanceof MainActivity) {
            CaffTrakBleService svc = ((MainActivity) getActivity()).getBleService();
            if (svc != null) onServiceReady(svc);
        }
    }

    // ===== BLE SERVICE OBSERVATION =====
    // Called by MainActivity when service is bound

    public void onServiceReady(CaffTrakBleService service) {
        this.bleService = service;

        long todayStart = getTodayStartMs();

        // Observe sip events from Room — auto-updates when new events are inserted
        // This is the Sprint 1 requirement: "Drive History from repository query results"
        service.getSipEventRepository().getEventsSince(todayStart)
                .observe(getViewLifecycleOwner(), events -> {
                    if (events == null || events.isEmpty()) {
                        tvHistoryTotal.setText("0mg");
                        tvHistoryDrinks.setText("0");
                        tvEmptyState.setVisibility(View.VISIBLE);
                        rvDrinkLog.setVisibility(View.GONE);
                        caffeineChart.clear();
                        caffeineChart.invalidate();
                        return;
                    }

                    tvEmptyState.setVisibility(View.GONE);
                    rvDrinkLog.setVisibility(View.VISIBLE);

                    // Update summary stats
                    float totalCaffeine = 0;
                    for (SipEvent event : events) {
                        totalCaffeine += event.getCaffeineMg();
                    }
                    tvHistoryTotal.setText(String.format(Locale.US, "%.0fmg", totalCaffeine));
                    tvHistoryDrinks.setText(String.valueOf(events.size()));

                    // Update adapter (events already sorted newest first from DAO)
                    adapter.updateEvents(events);

                    // Update chart
                    updateChart(events);
                });
    }

    // ===== CHART SETUP =====

    private void setupChart() {
        caffeineChart.setBackgroundColor(Color.TRANSPARENT);
        caffeineChart.setDrawGridBackground(false);
        caffeineChart.getDescription().setEnabled(false);
        caffeineChart.setTouchEnabled(true);
        caffeineChart.setDragEnabled(true);
        caffeineChart.setScaleEnabled(false);
        caffeineChart.getLegend().setEnabled(false);

        XAxis xAxis = caffeineChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(Color.parseColor("#9CA3AF"));
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(4f);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int hour = (int) value % 24;
                if (hour == 0) return "12am";
                if (hour == 12) return "12pm";
                if (hour < 12) return hour + "am";
                return (hour - 12) + "pm";
            }
        });

        YAxis leftAxis = caffeineChart.getAxisLeft();
        leftAxis.setTextColor(Color.parseColor("#9CA3AF"));
        leftAxis.setDrawGridLines(true);
        leftAxis.setGridColor(Color.parseColor("#2A2D35"));
        leftAxis.setAxisMinimum(0f);

        caffeineChart.getAxisRight().setEnabled(false);
    }

    // ===== CHART DATA =====

    private void updateChart(List<SipEvent> events) {
        // Load sensitivity
        String sensitivity = SettingsFragment.getSensitivity(getContext());
        switch (sensitivity) {
            case "low": halfLifeMs = 6.0 * 60 * 60 * 1000; break;
            case "high": halfLifeMs = 4.0 * 60 * 60 * 1000; break;
            default: halfLifeMs = 5.0 * 60 * 60 * 1000; break;
        }
        decayConstant = Math.log(2) / halfLifeMs;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long midnightMs = cal.getTimeInMillis();

        List<Entry> entries = new ArrayList<>();
        for (int minutes = 0; minutes <= 24 * 60; minutes += 10) {
            long pointTime = midnightMs + (minutes * 60 * 1000L);
            double caffeine = 0;

            for (SipEvent event : events) {
                if (pointTime >= event.getTimestamp()) {
                    double elapsed = pointTime - event.getTimestamp();
                    caffeine += event.getCaffeineMg() * Math.exp(-decayConstant * elapsed);
                }
            }

            entries.add(new Entry(minutes / 60f, (float) caffeine));
        }

        LineDataSet dataSet = new LineDataSet(entries, "Caffeine (mg)");
        dataSet.setColor(Color.parseColor("#34D399"));
        dataSet.setDrawFilled(true);
        dataSet.setFillColor(Color.parseColor("#34D399"));
        dataSet.setFillAlpha(50);
        dataSet.setDrawCircles(false);
        dataSet.setDrawValues(false);
        dataSet.setLineWidth(2f);
        dataSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);

        caffeineChart.setData(new LineData(dataSet));
        caffeineChart.invalidate();
    }

    // ===== TAB SWITCH REFRESH =====

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // LiveData auto-refreshes, no manual update needed
    }

    // ===== HELPER =====

    private long getTodayStartMs() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }
}
